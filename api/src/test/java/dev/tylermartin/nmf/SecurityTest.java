package dev.tylermartin.nmf;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
	void healthIsPublic() throws Exception {
		mvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

}
