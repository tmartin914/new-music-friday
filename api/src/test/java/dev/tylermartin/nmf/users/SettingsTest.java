package dev.tylermartin.nmf.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class SettingsTest extends IntegrationTest {

	@Test
	void savesZipRadiusAndEmailPreference() throws Exception {
		save("""
				{"zip": "10001", "radiusMiles": 50, "emailsEnabled": false}
				""").andExpect(status().isOk())
			.andExpect(jsonPath("$.zip").value("10001"))
			.andExpect(jsonPath("$.radiusMiles").value(50))
			.andExpect(jsonPath("$.unsubscribed").value(true));

		Map<String, Object> row = jdbc.sql("SELECT zip, radius_miles, unsubscribed FROM users WHERE auth0_sub = :sub")
			.param("sub", USER_SUB)
			.query()
			.singleRow();
		assertThat(row).containsEntry("zip", "10001").containsEntry("radius_miles", 50).containsEntry("unsubscribed", true);
	}

	@Test
	void blankZipClearsIt() throws Exception {
		save("""
				{"zip": "10001", "radiusMiles": 25, "emailsEnabled": true}
				""").andExpect(status().isOk());
		save("""
				{"zip": "", "radiusMiles": 25, "emailsEnabled": true}
				""").andExpect(status().isOk()).andExpect(jsonPath("$.zip").doesNotExist());
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"zip\": \"1234\", \"radiusMiles\": 25, \"emailsEnabled\": true}",
			"{\"zip\": \"00000\", \"radiusMiles\": 25, \"emailsEnabled\": true}",
			"{\"zip\": \"10001\", \"radiusMiles\": 1, \"emailsEnabled\": true}",
			"{\"zip\": \"10001\", \"radiusMiles\": 500, \"emailsEnabled\": true}",
			"{\"zip\": \"10001\", \"radiusMiles\": 25}" })
	void rejectsInvalidSettings(String body) throws Exception {
		save(body).andExpect(status().isBadRequest());
	}

	private ResultActions save(String body) throws Exception {
		return mvc.perform(put("/me/settings").header("Authorization", bearer(USER_TOKEN))
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

}
