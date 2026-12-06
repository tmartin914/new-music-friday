package dev.tylermartin.nmf.spotify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static dev.tylermartin.nmf.spotify.FakeSpotify.album;
import static dev.tylermartin.nmf.spotify.FakeSpotify.albumPage;
import static dev.tylermartin.nmf.spotify.FakeSpotify.requestsTo;
import static dev.tylermartin.nmf.spotify.FakeSpotify.respond;

import dev.tylermartin.nmf.IntegrationTest;
import dev.tylermartin.nmf.releases.ReleaseService;
import dev.tylermartin.nmf.spotify.FakeSpotify.Request;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The real client, retry and pause bookkeeping against a fake Spotify on localhost. */
class SpotifyClientTest extends IntegrationTest {

	@DynamicPropertySource
	static void spotifyUrls(DynamicPropertyRegistry registry) {
		FakeSpotify.register(registry);
	}

	@Autowired
	SpotifyClient client;

	@Autowired
	ReleaseService releases;

	@Autowired
	SpotifyQuota quota;

	@BeforeEach
	void resetFake() {
		FakeSpotify.reset(quota);
	}

	@Test
	void searchSendsTheAppTokenAndReusesIt() {
		respond("/v1/search", 200, """
				{"artists": {"items": [{"id": "06HL4z0CvFAxyc27GXpf02", "name": "Taylor Swift",
				  "images": [{"url": "https://i.scdn.co/big", "width": 640, "height": 640}]}]}}
				""");
		respond("/v1/search", 200, "{\"artists\": {\"items\": []}}");

		assertThat(client.searchArtists("taylor")).singleElement().satisfies(artist -> {
			assertThat(artist.name()).isEqualTo("Taylor Swift");
			assertThat(artist.imageUrl()).isEqualTo("https://i.scdn.co/big");
		});
		assertThat(client.searchArtists("nobody")).isEmpty();

		assertThat(requestsTo("/api/token")).as("token cached between calls").hasSizeLessThanOrEqualTo(1);
		assertThat(requestsTo("/v1/search")).hasSize(2)
			.allSatisfy(request -> assertThat(request.authorization()).isEqualTo("Bearer app-token"));
	}

	@Test
	void albumsReleasedSinceKeepsRecentReleasesCreditedToTheArtistAndStopsPaging() {
		String artist = "06HL4z0CvFAxyc27GXpf02";
		respond("/v1/artists/" + artist + "/albums", 200, albumPage(true, album("new-album", "2026-12-04", artist),
				album("feature", "2026-12-04", "someone-else"), album("still-recent", "2026-11-20", artist)));
		respond("/v1/artists/" + artist + "/albums", 200, albumPage(true, album("old-album", "2026-01-01", artist)));
		respond("/v1/artists/" + artist + "/albums", 200, albumPage(false, album("new-single", "2026-11", artist),
				album("dated-single", "2026-12-01", artist)));

		List<SpotifyAlbum> albums = client.albumsReleasedSince(artist, LocalDate.parse("2026-11-01"));

		assertThat(albums).extracting(SpotifyAlbum::id)
			.containsExactly("new-album", "still-recent", "new-single", "dated-single");
		assertThat(albums.get(2).releaseDay()).as("month-only dates can't be placed in a week").isEmpty();
		assertThat(requestsTo("/v1/artists/" + artist + "/albums")).extracting(Request::query)
			.as("albums page 2 has nothing recent, so singles start; singles have no next page")
			.satisfiesExactly(q -> assertThat(q).contains("include_groups=album", "offset=0"),
					q -> assertThat(q).contains("include_groups=album", "offset=10"),
					q -> assertThat(q).contains("include_groups=single", "offset=0"));
	}

	@Test
	void unknownArtistIsEmpty() {
		respond("/v1/artists/missing", 404, "{\"error\": {\"status\": 404}}");
		assertThat(client.getArtist("missing")).isEmpty();
	}

	@Test
	void rejectedTokenIsReplacedOnce() {
		respond("/v1/search", 401, "{\"error\": {\"status\": 401}}");
		respond("/v1/search", 200, "{\"artists\": {\"items\": []}}");

		assertThat(client.searchArtists("anyone")).isEmpty();
		assertThat(requestsTo("/api/token")).as("fresh token after the 401").hasSizeGreaterThanOrEqualTo(1);
		assertThat(requestsTo("/v1/search")).hasSize(2);
	}

	@Test
	void shortRateLimitsAreWaitedOutAndCounted() {
		respond("/v1/search", 429, "{}", Map.of("Retry-After", "0"));
		respond("/v1/search", 200, "{\"artists\": {\"items\": []}}");

		assertThat(client.searchArtists("anyone")).isEmpty();
		assertThat(requestsTo("/v1/search")).hasSize(2);
		assertThat(jdbc.sql("SELECT calls FROM spotify_call_counts WHERE endpoint = 'search'")
			.query(Integer.class)
			.single()).isEqualTo(2);
	}

	@Test
	void longRateLimitPausesJustThatEndpointAndPersists() {
		respond("/v1/albums/a1/tracks", 429, "{\"error\": \"quota\"}", Map.of("Retry-After", "86400"));

		assertThatThrownBy(() -> client.albumTracks("a1")).isInstanceOfSatisfying(SpotifyRateLimitedException.class,
				e -> assertThat(e.getRetryAfter()).isEqualTo(Duration.ofDays(1)));
		assertThatThrownBy(() -> client.albumTracks("a1")).as("fails fast without calling Spotify")
			.isInstanceOf(SpotifyRateLimitedException.class);

		assertThat(requestsTo("/v1/albums/a1/tracks")).hasSize(1);
		assertThat(jdbc.sql("SELECT reason FROM spotify_rate_limits WHERE endpoint = 'album-tracks'")
			.query(String.class)
			.single()).contains("quota");
		assertThat(jdbc.sql("SELECT rate_limited FROM spotify_call_counts WHERE endpoint = 'album-tracks'")
			.query(Integer.class)
			.single()).isEqualTo(1);
	}

	@Test
	void releasesStoredWithoutTracksGetThemBeforeAPlaylistBuild() {
		long user = userId(USER_SUB);
		long artist = jdbc.sql("INSERT INTO artists (spotify_id, name) VALUES ('tyga', 'Tyga') RETURNING id")
			.query(Long.class)
			.single();
		jdbc.sql("INSERT INTO subscriptions (user_id, artist_id) VALUES (:user, :artist)")
			.param("user", user)
			.param("artist", artist)
			.update();
		long release = jdbc.sql("""
				INSERT INTO releases (spotify_album_id, name, type, total_tracks, release_date, credited_artists)
				VALUES ('birky', 'Birky', 'SINGLE', 1, '2026-12-04', '{Tyga}') RETURNING id
				""").query(Long.class).single();
		jdbc.sql("INSERT INTO release_artists (release_id, artist_id, position) VALUES (:release, :artist, 0)")
			.param("release", release)
			.param("artist", artist)
			.update();
		respond("/v1/albums/birky/tracks", 200, """
				{"items": [{"uri": "spotify:track:birky", "name": "Birky", "disc_number": 1, "track_number": 1,
				  "artists": [{"id": "tyga", "name": "Tyga"}]}], "next": null}
				""");
		LocalDate since = LocalDate.parse("2026-11-06");
		LocalDate until = LocalDate.parse("2026-12-06");

		releases.fetchMissingTracks(user, since, until);
		releases.fetchMissingTracks(user, since, until);

		assertThat(releases.playlistTrackUris(user, since, until)).containsExactly("spotify:track:birky");
		assertThat(requestsTo("/v1/albums/birky/tracks")).as("fetched once").hasSize(1);
	}

	@Test
	void aMissingTrackFetchThatFailsFailsLoudly() {
		long user = userId(USER_SUB);
		long artist = jdbc.sql("INSERT INTO artists (spotify_id, name) VALUES ('tyga', 'Tyga') RETURNING id")
			.query(Long.class)
			.single();
		jdbc.sql("INSERT INTO subscriptions (user_id, artist_id) VALUES (:user, :artist)")
			.param("user", user)
			.param("artist", artist)
			.update();
		long release = jdbc.sql("""
				INSERT INTO releases (spotify_album_id, name, type, total_tracks, release_date, credited_artists)
				VALUES ('broken', 'Balcony', 'SINGLE', 1, '2026-11-13', '{Tyga}') RETURNING id
				""").query(Long.class).single();
		jdbc.sql("INSERT INTO release_artists (release_id, artist_id, position) VALUES (:release, :artist, 0)")
			.param("release", release)
			.param("artist", artist)
			.update();
		respond("/v1/albums/broken/tracks", 404, "{\"error\": {\"status\": 404}}");

		assertThatThrownBy(() -> releases.fetchMissingTracks(user, LocalDate.parse("2026-11-06"),
				LocalDate.parse("2026-12-06")))
			.isInstanceOfSatisfying(SpotifyException.class,
					e -> assertThat(e.getBody().getDetail()).isEqualTo(SpotifyException.USER_MESSAGE));
		verify(mailer, timeout(5000)).sendToAdmin(eq("Spotify album-tracks failed: HTTP 404"),
				contains("Endpoint: album-tracks"));
	}

	@Test
	void anExpectedNotFoundIsNotAFailure() {
		respond("/v1/artists/gone", 404, "{\"error\": {\"status\": 404}}");

		assertThat(client.getArtist("gone")).isEmpty();
		verify(mailer, after(500).never()).sendToAdmin(anyString(), anyString());
	}

}
