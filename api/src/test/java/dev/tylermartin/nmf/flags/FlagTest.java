package dev.tylermartin.nmf.flags;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class FlagTest extends IntegrationTest {

	@Autowired
	FlagService flags;

	@Test
	void overrideWinsOverTheGlobalSetting() throws Exception {
		long userId = userId(USER_SUB);
		long adminId = userId(ADMIN_SUB);

		setOverride("concerts", userId, true);
		assertThat(flags.isEnabled(Flag.CONCERTS, userId)).isTrue();
		assertThat(flags.isEnabled(Flag.CONCERTS, adminId)).isFalse();
		assertThat(flags.anyEnabled(Flag.CONCERTS)).isTrue();

		setGlobal("concerts", true);
		setOverride("concerts", userId, false);
		assertThat(flags.isEnabled(Flag.CONCERTS, userId)).isFalse();
		assertThat(flags.isEnabled(Flag.CONCERTS, adminId)).isTrue();

		mvc.perform(delete("/admin/flags/concerts/overrides/" + userId).header("Authorization", bearer(ADMIN_TOKEN)))
			.andExpect(status().isNoContent());
		assertThat(flags.isEnabled(Flag.CONCERTS, userId)).isTrue();
	}

	@Test
	void usersSeeTheirOwnEffectiveFlags() throws Exception {
		setOverride("concerts", userId(USER_SUB), true);
		mvc.perform(get("/me/flags").header("Authorization", bearer(USER_TOKEN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.concerts").value(true))
			.andExpect(jsonPath("$['playlist-build']").value(true));
	}

	@Test
	void changesAreAuditedWithBeforeAndAfter() throws Exception {
		long userId = userId(USER_SUB);
		setGlobal("playlist-build", false);
		setOverride("concerts", userId, true);

		assertThat(jdbc.sql("SELECT action || ' ' || before_state::text || ' -> ' || after_state::text FROM audit_log ORDER BY id")
			.query(String.class)
			.list()).containsExactly(
					"FLAG_CHANGED {\"flag\": \"playlist-build\", \"enabled\": true} -> {\"flag\": \"playlist-build\", \"enabled\": false}",
					"FLAG_OVERRIDE_CHANGED {\"flag\": \"concerts\", \"override\": \"none\"} -> {\"flag\": \"concerts\", \"override\": true}");
	}

	@Test
	void unknownFlagIsNotFound() throws Exception {
		mvc.perform(put("/admin/flags/nope").header("Authorization", bearer(ADMIN_TOKEN))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"enabled\": true}")).andExpect(status().isNotFound());
	}

	@Test
	void overrideForAnUnknownUserIsNotFound() throws Exception {
		mvc.perform(put("/admin/flags/concerts/overrides/999").header("Authorization", bearer(ADMIN_TOKEN))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"enabled\": true}")).andExpect(status().isNotFound());
	}

	private void setGlobal(String key, boolean enabled) throws Exception {
		mvc.perform(put("/admin/flags/" + key).header("Authorization", bearer(ADMIN_TOKEN))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"enabled\": " + enabled + "}")).andExpect(status().isNoContent());
	}

	private void setOverride(String key, long userId, boolean enabled) throws Exception {
		mvc.perform(put("/admin/flags/" + key + "/overrides/" + userId).header("Authorization", bearer(ADMIN_TOKEN))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"enabled\": " + enabled + "}")).andExpect(status().isNoContent());
	}

}
