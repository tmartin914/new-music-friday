package dev.tylermartin.nmf.spotify;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/** Spotify Web API calls made as the app itself (client-credentials grant), not on behalf of a user. */
@Component
public class SpotifyClient {

	/** The endpoint with the scarcest quota: one or more calls per artist per refresh. */
	public static final String ARTIST_ALBUMS = "artist-albums";

	private static final int ALBUM_PAGE_SIZE = 10;
	private static final int MAX_ALBUM_PAGES = 10;
	private static final int TRACK_PAGE_SIZE = 50;
	private static final int MAX_TRACK_PAGES = 10;
	private static final Duration TOKEN_EXPIRY_MARGIN = Duration.ofMinutes(1);

	private final SpotifyHttp http;
	private final SpotifyProperties properties;
	private final ReentrantLock tokenLock = new ReentrantLock();
	private volatile AccessToken token;

	public SpotifyClient(SpotifyHttp http, SpotifyProperties properties) {
		this.http = http;
		this.properties = properties;
	}

	public List<SpotifyArtist> searchArtists(String query) {
		SearchResponse response = call("search", () -> http.api()
			.get()
			.uri("/search?q={query}&type=artist&limit=10", query)
			.headers(headers -> headers.setBearerAuth(accessToken()))
			.retrieve()
			.body(SearchResponse.class));
		return response.artists().items();
	}

	public Optional<SpotifyArtist> getArtist(String spotifyId) {
		try {
			return Optional.ofNullable(call("artist", () -> http.api()
				.get()
				.uri("/artists/{id}", spotifyId)
				.headers(headers -> headers.setBearerAuth(accessToken()))
				.retrieve()
				.body(SpotifyArtist.class), true));
		}
		catch (SpotifyException e) {
			if (e.getCause() instanceof HttpClientErrorException.NotFound) {
				return Optional.empty();
			}
			throw e;
		}
	}

	/**
	 * Albums and singles (not "appears on") credited to the artist and released on or after {@code since}. Spotify
	 * returns each group newest first, so paging stops at the first page with nothing recent.
	 */
	public List<SpotifyAlbum> albumsReleasedSince(String artistId, LocalDate since) {
		List<SpotifyAlbum> albums = new ArrayList<>();
		for (String group : List.of("album", "single")) {
			for (int page = 0; page < MAX_ALBUM_PAGES; page++) {
				int offset = page * ALBUM_PAGE_SIZE;
				AlbumPage response = call(ARTIST_ALBUMS, () -> http.api()
					.get()
					.uri("/artists/{id}/albums?include_groups={group}&market={market}&limit={limit}&offset={offset}",
							artistId, group, properties.market(), ALBUM_PAGE_SIZE, offset)
					.headers(headers -> headers.setBearerAuth(accessToken()))
					.retrieve()
					.body(AlbumPage.class));
				List<SpotifyAlbum> recent = response.items()
					.stream()
					.filter(album -> !album.earliestReleaseDay().isBefore(since))
					.toList();
				recent.stream().filter(album -> album.creditPosition(artistId) >= 0).forEach(albums::add);
				if (recent.isEmpty() || response.next() == null) {
					break;
				}
			}
		}
		return albums;
	}

	public List<SpotifyTrack> albumTracks(String albumId) {
		List<SpotifyTrack> tracks = new ArrayList<>();
		for (int page = 0; page < MAX_TRACK_PAGES; page++) {
			int offset = page * TRACK_PAGE_SIZE;
			TrackPage response = call("album-tracks", () -> http.api()
				.get()
				.uri("/albums/{id}/tracks?market={market}&limit={limit}&offset={offset}", albumId, properties.market(),
						TRACK_PAGE_SIZE, offset)
				.headers(headers -> headers.setBearerAuth(accessToken()))
				.retrieve()
				.body(TrackPage.class));
			tracks.addAll(response.items());
			if (response.next() == null) {
				break;
			}
		}
		return tracks;
	}

	private <T> T call(String endpoint, Supplier<T> request) {
		return call(endpoint, request, false);
	}

	/** Retries once after a 401 with a fresh token. */
	private <T> T call(String endpoint, Supplier<T> request, boolean notFoundExpected) {
		for (int attempt = 1;; attempt++) {
			try {
				return http.withRateLimitRetry(endpoint, request, notFoundExpected);
			}
			catch (HttpClientErrorException.Unauthorized e) {
				if (attempt >= 2) {
					throw new SpotifyException("Spotify rejected the app credentials", e);
				}
				token = null;
			}
			catch (RestClientException e) {
				throw new SpotifyException("Spotify request failed", e);
			}
		}
	}

	private String accessToken() {
		AccessToken current = token;
		if (current != null && current.isValid()) {
			return current.value();
		}
		tokenLock.lock();
		try {
			if (token == null || !token.isValid()) {
				token = requestToken();
			}
			return token.value();
		}
		finally {
			tokenLock.unlock();
		}
	}

	private AccessToken requestToken() {
		var form = new LinkedMultiValueMap<String, String>();
		form.add("grant_type", "client_credentials");
		TokenResponse response = http.accounts()
			.post()
			.uri("/api/token")
			.headers(headers -> headers.setBasicAuth(properties.clientId(), properties.clientSecret()))
			.contentType(MediaType.APPLICATION_FORM_URLENCODED)
			.body(form)
			.retrieve()
			.body(TokenResponse.class);
		Instant expiresAt = Instant.now().plusSeconds(response.expiresIn()).minus(TOKEN_EXPIRY_MARGIN);
		return new AccessToken(response.accessToken(), expiresAt);
	}

	private record AccessToken(String value, Instant expiresAt) {
		boolean isValid() {
			return Instant.now().isBefore(expiresAt);
		}
	}

	private record TokenResponse(@JsonProperty("access_token") String accessToken,
			@JsonProperty("expires_in") long expiresIn) {
	}

	private record SearchResponse(ArtistPage artists) {
	}

	private record ArtistPage(List<SpotifyArtist> items) {
	}

	private record AlbumPage(List<SpotifyAlbum> items, String next) {
	}

	private record TrackPage(List<SpotifyTrack> items, String next) {
	}

}
