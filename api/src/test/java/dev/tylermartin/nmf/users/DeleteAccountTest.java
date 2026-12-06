package dev.tylermartin.nmf.users;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import org.junit.jupiter.api.Test;

class DeleteAccountTest extends IntegrationTest {

	@Test
	void deletesEverythingStoredForTheUserOnly() throws Exception {
		long user = userId(USER_SUB);
		long admin = userId(ADMIN_SUB);
		long artist = jdbc.sql("INSERT INTO artists (spotify_id, name) VALUES ('artist-1', 'Artist') RETURNING id")
			.query(Long.class)
			.single();
		for (long id : new long[] { user, admin }) {
			jdbc.sql("INSERT INTO subscriptions (user_id, artist_id) VALUES (:user, :artist)")
				.param("user", id)
				.param("artist", artist)
				.update();
		}
		jdbc.sql("INSERT INTO usage_events (user_id, limit_key) VALUES (:user, 'playlist-update')")
			.param("user", user)
			.update();
		jdbc.sql("INSERT INTO audit_log (actor_user_id, action, target_user_id) VALUES (:admin, 'TEST', :user)")
			.param("admin", admin)
			.param("user", user)
			.update();

		mvc.perform(delete("/me").header("Authorization", bearer(USER_TOKEN))).andExpect(status().isNoContent());

		assertThat(count("SELECT count(*) FROM users WHERE id = " + user)).isZero();
		assertThat(count("SELECT count(*) FROM subscriptions WHERE user_id = " + user)).isZero();
		assertThat(count("SELECT count(*) FROM usage_events WHERE user_id = " + user)).isZero();
		assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'TEST' AND target_user_id IS NULL")).isOne();
		assertThat(count("SELECT count(*) FROM subscriptions WHERE user_id = " + admin)).isOne();
		assertThat(count("SELECT count(*) FROM artists")).isOne();
	}

	@Test
	void signingInAgainStartsANewEmptyAccount() throws Exception {
		long before = userId(USER_SUB);

		mvc.perform(delete("/me").header("Authorization", bearer(USER_TOKEN))).andExpect(status().isNoContent());

		assertThat(userId(USER_SUB)).isNotEqualTo(before);
	}

	private long count(String sql) {
		return jdbc.sql(sql).query(Long.class).single();
	}

}
