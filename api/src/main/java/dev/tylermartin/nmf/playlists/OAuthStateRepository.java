package dev.tylermartin.nmf.playlists;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface OAuthStateRepository extends JpaRepository<OAuthState, String> {

	/** Single use: deletes the state and returns its user, or empty if it is unknown, used, or expired. */
	@Transactional
	@Query(value = """
			DELETE FROM spotify_oauth_states WHERE state = :state
			RETURNING user_id AS "userId", expires_at AS "expiresAt", code_verifier AS "codeVerifier"
			""", nativeQuery = true)
	Optional<ConsumedState> consume(String state);

	interface ConsumedState {

		Long getUserId();

		Instant getExpiresAt();

		String getCodeVerifier();

	}

	@Modifying
	@Transactional
	@Query("DELETE FROM OAuthState s WHERE s.expiresAt < :now")
	int deleteExpired(Instant now);

}
