package dev.tylermartin.nmf.jobs;

import static dev.tylermartin.nmf.spotify.FakeSpotify.album;
import static dev.tylermartin.nmf.spotify.FakeSpotify.albumTracks;
import static dev.tylermartin.nmf.spotify.FakeSpotify.artistReleases;
import static dev.tylermartin.nmf.spotify.FakeSpotify.requestsTo;
import static dev.tylermartin.nmf.spotify.FakeSpotify.respond;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import dev.tylermartin.nmf.IntegrationTest;
import dev.tylermartin.nmf.email.Mailer;
import dev.tylermartin.nmf.playlists.SpotifyConnections;
import dev.tylermartin.nmf.spotify.FakeSpotify;
import dev.tylermartin.nmf.spotify.SpotifyProperties;
import dev.tylermartin.nmf.spotify.SpotifyQuota;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** The Friday run end to end against a fake Spotify, run synchronously. */
class WeeklyJobTest extends IntegrationTest {

	private static final String USER_EMAIL = "user@test.invalid";
	private static final String ADMIN_EMAIL = "admin@test.invalid";

	@DynamicPropertySource
	static void spotifyUrls(DynamicPropertyRegistry registry) {
		FakeSpotify.register(registry);
	}

	@Autowired
	WeeklyJob job;

	@Autowired
	PlaylistRebuilds playlistRebuilds;

	@Autowired
	JobRunRepository jobRuns;

	@Autowired
	SpotifyProperties spotifyProperties;

	@Autowired
	SpotifyQuota quota;

	LocalDate runDate;

	long user;

	long admin;

	@BeforeEach
	void followTyga() {
		FakeSpotify.reset(quota);
		runDate = job.today();
		user = userId(USER_SUB);
		admin = userId(ADMIN_SUB);
		long tyga = jdbc.sql("INSERT INTO artists (spotify_id, name) VALUES ('tyga', 'Tyga') RETURNING id")
			.query(Long.class)
			.single();
		jdbc.sql("INSERT INTO subscriptions (user_id, artist_id) VALUES (:user, :artist), (:admin, :artist)")
			.param("user", user)
			.param("admin", admin)
			.param("artist", tyga)
			.update();
	}

	@Test
	void aRunChecksEachArtistOnceBuildsPlaylistsAndEmailsEveryone() {
		artistReleases("tyga", album("birky", runDate.minusDays(1).toString(), "tyga"));
		albumTracks("birky", "tyga", "spotify:track:birky");
		SpotifyConnections.connect(jdbc, spotifyProperties, user, "pl1");
		respond("/v1/playlists/pl1", 200,
				"{\"id\": \"pl1\", \"external_urls\": {\"spotify\": \"https://open.spotify.com/playlist/pl1\"}}");
		respond("/v1/playlists/pl1/items", 200, "{}");

		run();

		assertThat(status()).containsEntry("status", "SUCCEEDED")
			.containsEntry("artists_checked", 1)
			.containsEntry("playlists_built", 1)
			.containsEntry("emails_sent", 2);
		assertThat(requestsTo("/v1/artists/tyga/albums")).hasSize(2);
		assertThat(requestsTo("/v1/playlists/pl1/items")).singleElement()
			.satisfies(request -> assertThat(request.body()).contains("spotify:track:birky"));
		verify(mailer).send(argThat(message -> message.to().equals(USER_EMAIL)
				&& message.text().contains("open.spotify.com/playlist/pl1")));
		verify(mailer).send(argThat(message -> message.to().equals(ADMIN_EMAIL)));
		assertThat(jobRuns.claim(runDate)).as("a finished run isn't claimed again").isEmpty();
	}

	@Test
	void aRetryOnlyEmailsTheUsersWhoDidntGetOne() {
		artistReleases("tyga", album("birky", runDate.minusDays(1).toString(), "tyga"));
		albumTracks("birky", "tyga", "spotify:track:birky");
		doThrow(new MailSendException("smtp down")).doNothing().when(mailer).send(argThat(sentTo(USER_EMAIL)));

		run();

		assertThat(status()).containsEntry("status", "FAILED")
			.containsEntry("emails_sent", 1)
			.containsEntry("emails_failed", 1);
		verify(mailer).sendToAdmin(eq("New Music Friday run failed (" + runDate + ")"),
				contains("1 email(s) failed"));

		run();

		assertThat(status()).containsEntry("status", "SUCCEEDED").containsEntry("emails_sent", 2);
		assertThat(requestsTo("/v1/artists/tyga/albums")).as("the retry skips artists already checked").hasSize(2);
		verify(mailer, times(2)).send(argThat(sentTo(USER_EMAIL)));
		verify(mailer, times(1)).send(argThat(sentTo(ADMIN_EMAIL)));
	}

	@Test
	void aSpotifyRateLimitFailsTheRunBeforeAnyEmail() {
		respond("/v1/artists/tyga/albums", 429, "{}", Map.of("Retry-After", "86400"));

		run();

		assertThat(status()).containsEntry("status", "FAILED");
		assertThat((String) status().get("error")).contains("Spotify rate limit stopped the release refresh");
		verify(mailer, never()).send(any());
		verify(mailer).sendToAdmin(eq("New Music Friday run failed (" + runDate + ")"), contains("rate limit"));
	}

	@Test
	void aFailedPlaylistIsRecordedButEmailsStillGoOut() {
		artistReleases("tyga", album("birky", runDate.minusDays(1).toString(), "tyga"));
		albumTracks("birky", "tyga", "spotify:track:birky");
		SpotifyConnections.connect(jdbc, spotifyProperties, user, "pl1");
		respond("/v1/playlists/pl1", 200,
				"{\"id\": \"pl1\", \"external_urls\": {\"spotify\": \"https://open.spotify.com/playlist/pl1\"}}");

		run();

		assertThat(status()).containsEntry("status", "SUCCEEDED")
			.containsEntry("playlist_failures", 1)
			.containsEntry("emails_sent", 2);
		assertThat(jdbc.sql("SELECT last_error FROM spotify_connections WHERE user_id = :user")
			.param("user", user)
			.query(String.class)
			.single()).isNotBlank();
	}

	@Test
	void aPlaylistRebuildFetchesOnlyArtistsNotCheckedSinceFriday() {
		jdbc.sql("UPDATE artists SET releases_checked_at = now()").update();
		SpotifyConnections.connect(jdbc, spotifyProperties, user, "pl1");
		queuePlaylist();

		playlistRebuilds.rebuild(user, runDate);

		assertThat(requestsTo("/v1/artists/tyga/albums")).isEmpty();

		jdbc.sql("UPDATE artists SET releases_checked_at = NULL").update();
		artistReleases("tyga", album("birky", runDate.minusDays(1).toString(), "tyga"));
		albumTracks("birky", "tyga", "spotify:track:birky");
		queuePlaylist();

		playlistRebuilds.rebuild(user, runDate);

		assertThat(requestsTo("/v1/artists/tyga/albums")).hasSize(2);
		assertThat(requestsTo("/v1/playlists/pl1/items")).hasSize(2);
	}

	private void queuePlaylist() {
		respond("/v1/playlists/pl1", 200,
				"{\"id\": \"pl1\", \"external_urls\": {\"spotify\": \"https://open.spotify.com/playlist/pl1\"}}");
		respond("/v1/playlists/pl1/items", 200, "{}");
	}

	private void run() {
		Long runId = jobRuns.claim(runDate).orElseThrow();
		job.run(runId, runDate);
	}

	private Map<String, Object> status() {
		return jdbc.sql("""
				SELECT status, artists_checked, playlists_built, playlist_failures, emails_sent, emails_failed, error
				FROM job_runs WHERE run_date = :date
				""").param("date", runDate).query().singleRow();
	}

	private static org.mockito.ArgumentMatcher<Mailer.Message> sentTo(String email) {
		return message -> message != null && message.to().equals(email);
	}

}
