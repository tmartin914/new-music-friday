package dev.tylermartin.nmf.limits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class UsageLimitsTest extends IntegrationTest {

	private static final String ARTIST_ID = "06HL4z0CvFAxyc27GXpf02";

	@Autowired
	UsageLimits limits;

	@Test
	void allowanceCountsUsesInTheWindow() {
		long userId = userId(USER_SUB);
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		usedAt(userId, Limit.PLAYLIST_UPDATE, now.minus(Duration.ofHours(25)));
		usedAt(userId, Limit.PLAYLIST_UPDATE, now.minus(Duration.ofHours(3)));

		var allowance = limits.allowance(userId, false, Limit.PLAYLIST_UPDATE);
		assertThat(allowance.max()).isEqualTo(3);
		assertThat(allowance.remaining()).isEqualTo(2);
		assertThat(allowance.nextAt()).isNull();
	}

	@Test
	void whenNoneRemainTheOldestUseInTheWindowSaysWhenOneFreesUp() {
		long userId = userId(USER_SUB);
		Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		Instant oldest = now.minus(Duration.ofHours(20));
		usedAt(userId, Limit.PLAYLIST_UPDATE, oldest);
		usedAt(userId, Limit.PLAYLIST_UPDATE, now.minus(Duration.ofHours(10)));
		usedAt(userId, Limit.PLAYLIST_UPDATE, now.minus(Duration.ofHours(1)));

		var allowance = limits.allowance(userId, false, Limit.PLAYLIST_UPDATE);
		assertThat(allowance.remaining()).isZero();
		assertThat(allowance.nextAt()).isEqualTo(oldest.plus(Duration.ofHours(24)));
	}

	@Test
	void adminsAreUnlimitedAndNotRecorded() {
		long adminId = userId(ADMIN_SUB);
		for (int i = 0; i < Limit.PLAYLIST_UPDATE.defaultMax() + 2; i++) {
			limits.consume(adminId, true, Limit.PLAYLIST_UPDATE);
		}
		assertThat(limits.allowance(adminId, true, Limit.PLAYLIST_UPDATE).max()).isNull();
		assertThat(jdbc.sql("SELECT count(*) FROM usage_events").query(Integer.class).single()).isZero();
	}

	@Test
	void adminOverridesChangeTheLimitAndAreAudited() throws Exception {
		long userId = userId(USER_SUB);
		usedAt(userId, Limit.PLAYLIST_UPDATE, Instant.now().minus(Duration.ofHours(1)));

		setLimit(userId, "playlist-update", "1").andExpect(status().isNoContent());
		assertThat(limits.allowance(userId, false, Limit.PLAYLIST_UPDATE).remaining()).isZero();

		setLimit(userId, "playlist-update", "0").andExpect(status().isNoContent());
		assertThat(limits.allowance(userId, false, Limit.PLAYLIST_UPDATE).nextAt())
			.as("never frees up while turned off")
			.isNull();

		setLimit(userId, "playlist-update", "null").andExpect(status().isNoContent());
		assertThat(limits.allowance(userId, false, Limit.PLAYLIST_UPDATE).max()).isNull();

		mvc.perform(get("/admin/users").header("Authorization", bearer(ADMIN_TOKEN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.limits.length()").value(Limit.values().length))
			.andExpect(jsonPath("$.limitOverrides['" + userId + "']['playlist-update']").doesNotExist())
			.andExpect(jsonPath("$.limitOverrides['" + userId + "']").exists());

		mvc.perform(delete("/admin/users/" + userId + "/limits/playlist-update").header("Authorization",
				bearer(ADMIN_TOKEN)))
			.andExpect(status().isNoContent());
		assertThat(limits.allowance(userId, false, Limit.PLAYLIST_UPDATE).max()).isEqualTo(3);

		assertThat(jdbc.sql("SELECT after_state::text FROM audit_log WHERE action = 'LIMIT_OVERRIDE_CHANGED' ORDER BY id")
			.query(String.class)
			.list()).containsExactly("{\"max\": 1, \"limit\": \"playlist-update\"}",
					"{\"max\": 0, \"limit\": \"playlist-update\"}",
					"{\"max\": \"unlimited\", \"limit\": \"playlist-update\"}",
					"{\"max\": \"default\", \"limit\": \"playlist-update\"}");
	}

	@Test
	void rejectsBadOverrides() throws Exception {
		long userId = userId(USER_SUB);
		setLimit(userId, "playlist-update", "-1").andExpect(status().isBadRequest());
		setLimit(userId, "no-such-limit", "2").andExpect(status().isNotFound());
		setLimit(999_999, "playlist-update", "2").andExpect(status().isNotFound());
		mvc.perform(put("/admin/users/" + userId + "/limits/playlist-update").header("Authorization", bearer(USER_TOKEN))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"max\": 5}")).andExpect(status().isForbidden());
	}

	@Test
	void cachedSearchesAreFreeEvenWhenSearchIsOff() throws Exception {
		long userId = userId(USER_SUB);
		jdbc.sql("""
				INSERT INTO artist_search_cache (query, results) VALUES ('taylor swift',
				'[{"spotifyId": "06HL4z0CvFAxyc27GXpf02", "name": "Taylor Swift", "imageUrl": null, "spotifyUrl": null}]')
				""").update();
		setLimit(userId, "artist-search", "0").andExpect(status().isNoContent());

		search("  Taylor   SWIFT ").andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Taylor Swift"));
		search("drake").andExpect(status().isForbidden());
		assertThat(jdbc.sql("SELECT count(*) FROM usage_events").query(Integer.class).single()).isZero();
	}

	@Test
	void staleCachedSearchesCountAgainstTheLimit() throws Exception {
		long userId = userId(USER_SUB);
		jdbc.sql("""
				INSERT INTO artist_search_cache (query, results, fetched_at) VALUES ('sza', '[]', now() - interval '25 hours')
				""").update();
		for (int i = 0; i < Limit.ARTIST_SEARCH.defaultMax(); i++) {
			usedAt(userId, Limit.ARTIST_SEARCH, Instant.now().minusSeconds(10));
		}
		search("sza").andExpect(status().isTooManyRequests());
	}

	@Test
	void newFollowsAreLimitedButRefollowingIsFree() throws Exception {
		long userId = userId(USER_SUB);
		long artistId = jdbc.sql("INSERT INTO artists (spotify_id, name) VALUES (:id, 'Taylor Swift') RETURNING id")
			.param("id", ARTIST_ID)
			.query(Long.class)
			.single();

		follow().andExpect(status().isOk());
		assertThat(limits.allowance(userId, false, Limit.ARTIST_FOLLOW).used()).isEqualTo(1);

		setLimit(userId, "artist-follow", "0").andExpect(status().isNoContent());
		follow().andExpect(status().isOk());

		jdbc.sql("DELETE FROM subscriptions WHERE user_id = :userId AND artist_id = :artistId")
			.param("userId", userId)
			.param("artistId", artistId)
			.update();
		follow().andExpect(status().isForbidden());
	}

	private ResultActions setLimit(long userId, String key, String max) throws Exception {
		return mvc.perform(put("/admin/users/" + userId + "/limits/" + key).header("Authorization", bearer(ADMIN_TOKEN))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"max\": " + max + "}"));
	}

	private ResultActions search(String query) throws Exception {
		return mvc.perform(get("/artists/search").param("q", query).header("Authorization", bearer(USER_TOKEN)));
	}

	private ResultActions follow() throws Exception {
		return mvc.perform(put("/me/subscriptions/" + ARTIST_ID).header("Authorization", bearer(USER_TOKEN)));
	}

	private void usedAt(long userId, Limit limit, Instant at) {
		jdbc.sql("INSERT INTO usage_events (user_id, limit_key, at) VALUES (:userId, :key, :at)")
			.param("userId", userId)
			.param("key", limit.key())
			.param("at", Timestamp.from(at))
			.update();
	}

}
