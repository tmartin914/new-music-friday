package dev.tylermartin.nmf.spotify;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/** Spotify calls made on behalf of a connected user (authorization-code grant with the client secret). */
@Component
public class SpotifyUserClient {

	public static final String SCOPES = "playlist-modify-private playlist-read-private";
	private static final int ITEMS_PER_REQUEST = 100;

	private final SpotifyHttp http;
	private final SpotifyProperties properties;

	public SpotifyUserClient(SpotifyHttp http, SpotifyProperties properties) {
		this.http = http;
		this.properties = properties;
	}

	/** @param refreshToken null when Spotify keeps the existing refresh token */
	public record Tokens(@JsonProperty("access_token") String accessToken,
			@JsonProperty("refresh_token") String refreshToken, String scope) {
	}

	public record Profile(String id, @JsonProperty("display_name") String displayName) {
	}

	public record Playlist(String id, @JsonProperty("external_urls") Map<String, String> externalUrls) {

		public String url() {
			return externalUrls == null ? null : externalUrls.get("spotify");
		}

	}

	public String authorizeUrl(String state, String codeChallenge) {
		return UriComponentsBuilder.fromUriString(properties.accountsUrl() + "/authorize")
			.queryParam("client_id", properties.clientId())
			.queryParam("response_type", "code")
			.queryParam("redirect_uri", properties.redirectUri())
			.queryParam("scope", SCOPES)
			.queryParam("state", state)
			.queryParam("code_challenge_method", "S256")
			.queryParam("code_challenge", codeChallenge)
			.queryParam("show_dialog", true)
			.encode()
			.toUriString();
	}

	public Tokens exchangeCode(String code, String codeVerifier) {
		var form = new LinkedMultiValueMap<String, String>();
		form.add("grant_type", "authorization_code");
		form.add("code", code);
		form.add("redirect_uri", properties.redirectUri());
		form.add("code_verifier", codeVerifier);
		return tokenRequest(form);
	}

	public Tokens refresh(String refreshToken) {
		var form = new LinkedMultiValueMap<String, String>();
		form.add("grant_type", "refresh_token");
		form.add("refresh_token", refreshToken);
		return tokenRequest(form);
	}

	public Profile me(String accessToken) {
		return call("me", () -> http.api()
			.get()
			.uri("/me")
			.headers(headers -> headers.setBearerAuth(accessToken))
			.retrieve()
			.body(Profile.class));
	}

	/** Empty if the playlist is gone (e.g. the user deleted it). */
	public Optional<Playlist> getPlaylist(String accessToken, String playlistId) {
		try {
			return Optional.ofNullable(call("playlist", () -> http.api()
				.get()
				.uri("/playlists/{id}?fields=id,external_urls", playlistId)
				.headers(headers -> headers.setBearerAuth(accessToken))
				.retrieve()
				.body(Playlist.class), true));
		}
		catch (SpotifyException e) {
			if (e.getCause() instanceof HttpClientErrorException.NotFound) {
				return Optional.empty();
			}
			throw e;
		}
	}

	public Playlist createPlaylist(String accessToken, String name, String description) {
		return call("create-playlist", () -> http.api()
			.post()
			.uri("/me/playlists")
			.headers(headers -> headers.setBearerAuth(accessToken))
			.contentType(MediaType.APPLICATION_JSON)
			.body(Map.of("name", name, "public", false, "description", description))
			.retrieve()
			.body(Playlist.class));
	}

	/** Replaces the whole playlist: the first 100 tracks with PUT, the rest appended in batches of 100. */
	public void replaceItems(String accessToken, String playlistId, List<String> trackUris) {
		putItems(accessToken, playlistId, trackUris.subList(0, Math.min(ITEMS_PER_REQUEST, trackUris.size())));
		for (int i = ITEMS_PER_REQUEST; i < trackUris.size(); i += ITEMS_PER_REQUEST) {
			List<String> batch = trackUris.subList(i, Math.min(i + ITEMS_PER_REQUEST, trackUris.size()));
			call("playlist-items", () -> http.api()
				.post()
				.uri("/playlists/{id}/items", playlistId)
				.headers(headers -> headers.setBearerAuth(accessToken))
				.contentType(MediaType.APPLICATION_JSON)
				.body(Map.of("uris", batch))
				.retrieve()
				.toBodilessEntity());
		}
	}

	private void putItems(String accessToken, String playlistId, List<String> trackUris) {
		call("playlist-items", () -> http.api()
			.put()
			.uri("/playlists/{id}/items", playlistId)
			.headers(headers -> headers.setBearerAuth(accessToken))
			.contentType(MediaType.APPLICATION_JSON)
			.body(Map.of("uris", trackUris))
			.retrieve()
			.toBodilessEntity());
	}

	private Tokens tokenRequest(MultiValueMap<String, String> form) {
		try {
			return http.withRateLimitRetry("user-token", () -> http.accounts()
				.post()
				.uri("/api/token")
				.headers(headers -> headers.setBasicAuth(properties.clientId(), properties.clientSecret()))
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.body(Tokens.class));
		}
		catch (HttpClientErrorException.BadRequest e) {
			if (e.getResponseBodyAsString().contains("invalid_grant")) {
				throw new SpotifyAuthorizationRevokedException(e);
			}
			throw new SpotifyException("Spotify token request failed", e);
		}
		catch (RestClientException e) {
			throw new SpotifyException("Spotify token request failed", e);
		}
	}

	private <T> T call(String endpoint, Supplier<T> request) {
		return call(endpoint, request, false);
	}

	private <T> T call(String endpoint, Supplier<T> request, boolean notFoundExpected) {
		try {
			return http.withRateLimitRetry(endpoint, request, notFoundExpected);
		}
		catch (HttpClientErrorException.Unauthorized e) {
			throw new SpotifyAuthorizationRevokedException(e);
		}
		catch (HttpClientErrorException.Forbidden e) {
			throw new SpotifyException(
					"Spotify refused the request; check the user is on the Spotify app's User Management list", e);
		}
		catch (RestClientException e) {
			throw new SpotifyException("Spotify request failed", e);
		}
	}

}
