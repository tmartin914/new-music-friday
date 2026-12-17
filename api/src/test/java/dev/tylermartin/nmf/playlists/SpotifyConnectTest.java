package dev.tylermartin.nmf.playlists;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import dev.tylermartin.nmf.spotify.FakeSpotify;
import dev.tylermartin.nmf.spotify.SpotifyQuota;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

class SpotifyConnectTest extends IntegrationTest {

	@DynamicPropertySource
	static void spotifyUrls(DynamicPropertyRegistry registry) {
		FakeSpotify.register(registry);
	}

	@Autowired
	SpotifyQuota quota;

	@BeforeEach
	void spotify() {
		FakeSpotify.reset(quota);
	}

	@Test
	void connectCallbackStoresConnection() throws Exception {
		long userId = userId(USER_SUB);
		jdbc.sql("INSERT INTO access_requests (user_id, status) VALUES (:userId, 'APPROVED')")
			.param("userId", userId)
			.update();
		FakeSpotify.respond("/v1/me", 200, "{\"id\": \"sp-user\", \"display_name\": \"Test User\"}");

		String body = mvc.perform(post("/me/spotify/connect").header("Authorization", bearer(USER_TOKEN)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		String authorizeUrl = extractJsonString(body, "url");
		String query = URI.create(authorizeUrl).getRawQuery();
		String state = Arrays.stream(query.split("&"))
			.filter(part -> part.startsWith("state="))
			.map(part -> part.substring("state=".length()))
			.findFirst()
			.orElseThrow();
		assertThat(authorizeUrl).contains("code_challenge=");

		mvc.perform(get("/spotify/callback").queryParam("code", "auth-code").queryParam("state", state))
			.andExpect(status().isFound())
			.andExpect(header().string("Location", "http://localhost:5173?spotify=connected"));

		assertThat(jdbc.sql("SELECT spotify_user_id FROM spotify_connections WHERE user_id = :userId")
			.param("userId", userId)
			.query(String.class)
			.single()).isEqualTo("sp-user");
	}

	private static String extractJsonString(String json, String field) {
		String marker = "\"" + field + "\":\"";
		int start = json.indexOf(marker);
		if (start < 0) {
			throw new IllegalArgumentException("Missing field " + field + " in " + json);
		}
		start += marker.length();
		int end = json.indexOf('"', start);
		return json.substring(start, end);
	}

}