package dev.tylermartin.nmf.playlists;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

class PlaylistLimitTest extends IntegrationTest {

	@Autowired
	PlaylistService playlists;

	@Test
	void defaultAllowanceCountsUpdatesInTheLast24Hours() {
		long userId = userId(USER_SUB);
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		requestedUpdateAt(userId, now.minus(Duration.ofHours(25)));
		requestedUpdateAt(userId, now.minus(Duration.ofHours(3)));

		var allowance = playlists.manualUpdateAllowance(userId);
		assertThat(allowance.limit()).isEqualTo(3);
		assertThat(allowance.remaining()).isEqualTo(2);
		assertThat(allowance.nextAt()).isNull();
	}

	@Test
	void whenNoneRemainTheOldestUpdateInTheWindowSaysWhenOneFreesUp() {
		long userId = userId(USER_SUB);
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		Instant oldest = now.minus(Duration.ofHours(20));
		requestedUpdateAt(userId, oldest);
		requestedUpdateAt(userId, now.minus(Duration.ofHours(10)));
		requestedUpdateAt(userId, now.minus(Duration.ofHours(1)));

		var allowance = playlists.manualUpdateAllowance(userId);
		assertThat(allowance.remaining()).isZero();
		assertThat(allowance.nextAt()).isEqualTo(oldest.plus(Duration.ofHours(24)));
	}

	@Test
	void adminOverrideChangesTheLimitAndIsAudited() throws Exception {
		long userId = userId(USER_SUB);
		requestedUpdateAt(userId, Instant.now().minus(Duration.ofHours(1)));

		setLimit(userId, "1").andExpect(status().isNoContent());
		var allowance = playlists.manualUpdateAllowance(userId);
		assertThat(allowance.limit()).isEqualTo(1);
		assertThat(allowance.remaining()).isZero();

		setLimit(userId, "0").andExpect(status().isNoContent());
		assertThat(playlists.manualUpdateAllowance(userId).nextAt()).as("never frees up while turned off").isNull();

		setLimit(userId, "null").andExpect(status().isNoContent());
		assertThat(playlists.manualUpdateAllowance(userId).limit()).isEqualTo(3);

		assertThat(jdbc.sql("SELECT after_state::text FROM audit_log WHERE action = 'PLAYLIST_LIMIT_CHANGED' ORDER BY id")
			.query(String.class)
			.list()).containsExactly("{\"playlistUpdateLimit\": 1}", "{\"playlistUpdateLimit\": 0}",
					"{\"playlistUpdateLimit\": \"default\"}");
	}

	@Test
	void rejectsOutOfRangeLimitsAndUnknownUsers() throws Exception {
		long userId = userId(USER_SUB);
		setLimit(userId, "51").andExpect(status().isBadRequest());
		setLimit(userId, "-1").andExpect(status().isBadRequest());
		setLimit(999_999, "2").andExpect(status().isNotFound());
	}

	private org.springframework.test.web.servlet.ResultActions setLimit(long userId, String limit) throws Exception {
		return mvc.perform(put("/admin/users/" + userId + "/playlist-limit").header("Authorization", bearer(ADMIN_TOKEN))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"limit\": " + limit + "}"));
	}

	private void requestedUpdateAt(long userId, Instant at) {
		jdbc.sql("""
				INSERT INTO audit_log (actor_user_id, action, target_user_id, at)
				VALUES (:userId, 'PLAYLIST_UPDATE_REQUESTED', :userId, :at)
				""").param("userId", userId).param("at", Timestamp.from(at)).update();
	}

}
