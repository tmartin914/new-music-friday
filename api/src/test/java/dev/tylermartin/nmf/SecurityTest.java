package dev.tylermartin.nmf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.users.EmailNotVerifiedException;
import java.time.Instant;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jwt.Jwt;

class SecurityTest extends IntegrationTest {

	@ParameterizedTest
	@ValueSource(strings = { "/admin/users", "/admin/flags", "/admin/audit", "/admin/job-runs", "/admin/spotify-quota",
			"/admin/spotify-access" })
	void adminEndpointsNeedTheAdminRole(String path) throws Exception {
		mvc.perform(get(path)).andExpect(status().isUnauthorized());
		mvc.perform(get(path).header("Authorization", bearer(USER_TOKEN))).andExpect(status().isForbidden());
		mvc.perform(get(path).header("Authorization", bearer(ADMIN_TOKEN))).andExpect(status().isOk());
	}

	@Test
	void auth0RolesClaimBecomesSpringRoles() throws Exception {
		mvc.perform(get("/me").header("Authorization", bearer(ADMIN_TOKEN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value("admin@test.invalid"))
			.andExpect(jsonPath("$.roles", Matchers.containsInAnyOrder("USER", "ADMIN")));
		mvc.perform(get("/me").header("Authorization", bearer(USER_TOKEN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.roles", Matchers.contains("USER")));
	}

	@Test
	void unverifiedEmailIsARecognizableProblem() throws Exception {
		given(jwtDecoder.decode("unverified-token")).willReturn(Jwt.withTokenValue("token")
			.header("alg", "RS256")
			.subject("auth0|unverified")
			.issuedAt(Instant.now())
			.expiresAt(Instant.now().plusSeconds(300))
			.claim("https://new-music-friday/roles", List.of())
			.build());
		mvc.perform(get("/me").header("Authorization", bearer("unverified-token")))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.type").value(EmailNotVerifiedException.TYPE.toString()));
		var users = jdbc.sql("SELECT count(*) FROM users WHERE auth0_sub = 'auth0|unverified'").query(Long.class).single();
		assertThat(users).isZero();
	}

	@Test
	void schedulerEndpointsTakeTheSharedSecretNotTokens() throws Exception {
		mvc.perform(post("/internal/concerts/refresh")).andExpect(status().isUnauthorized());
		mvc.perform(post("/internal/concerts/refresh").header("X-Job-Secret", "wrong")).andExpect(status().isUnauthorized());
		mvc.perform(post("/internal/concerts/refresh").header("Authorization", bearer(ADMIN_TOKEN)))
			.andExpect(status().isUnauthorized());
		mvc.perform(post("/internal/concerts/refresh").header("X-Job-Secret", JOBS_SECRET))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.artistsChecked").value(0));
	}

	@Test
	void onlyAdminsCanImportArtists() throws Exception {
		mvc.perform(post("/me/subscriptions/import").header("Authorization", bearer(USER_TOKEN))
			.contentType("application/json")
			.content("{\"spotifyArtistIds\": [\"06HL4z0CvFAxyc27GXpf02\"]}")).andExpect(status().isForbidden());
	}

	@Test
	void healthIsPublic() throws Exception {
		mvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

}
