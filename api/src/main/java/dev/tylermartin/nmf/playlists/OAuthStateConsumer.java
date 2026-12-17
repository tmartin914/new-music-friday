package dev.tylermartin.nmf.playlists;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Single-use OAuth state rows (verifier must survive the redirect round trip). */
@Repository
class OAuthStateConsumer {

	record Session(Long userId, Instant expiresAt, String codeVerifier) {
	}

	private final JdbcClient jdbc;

	OAuthStateConsumer(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	void insert(String state, long userId, Instant expiresAt, String codeVerifier) {
		jdbc.sql("""
				INSERT INTO spotify_oauth_states (state, user_id, expires_at, code_verifier)
				VALUES (:state, :userId, :expiresAt, :codeVerifier)
				""")
			.param("state", state)
			.param("userId", userId)
			.param("expiresAt", Timestamp.from(expiresAt))
			.param("codeVerifier", codeVerifier)
			.update();
	}

	Optional<Session> consume(String state) {
		return jdbc.sql("""
				DELETE FROM spotify_oauth_states WHERE state = :state
				RETURNING user_id, expires_at, code_verifier
				""")
			.param("state", state)
			.query((rs, rowNum) -> new Session(rs.getLong("user_id"),
					rs.getObject("expires_at", OffsetDateTime.class).toInstant(), rs.getString("code_verifier")))
			.optional();
	}

}