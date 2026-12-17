package dev.tylermartin.nmf.playlists;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface OAuthStateRepository extends JpaRepository<OAuthState, String> {

	@Modifying
	@Transactional
	@Query("DELETE FROM OAuthState s WHERE s.expiresAt < :now")
	int deleteExpired(Instant now);

}
