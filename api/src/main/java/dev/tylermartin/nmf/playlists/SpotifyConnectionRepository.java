package dev.tylermartin.nmf.playlists;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface SpotifyConnectionRepository extends JpaRepository<SpotifyConnection, Long> {

	List<SpotifyConnection> findAllByNeedsReconnectFalseOrderByUserId();

	/** Atomically takes the build lease unless another build holds a lease newer than {@code staleBefore}. */
	@Transactional
	@Query(nativeQuery = true, value = """
			UPDATE spotify_connections SET build_started_at = :now
			WHERE user_id = :userId AND (build_started_at IS NULL OR build_started_at < :staleBefore)
			RETURNING user_id
			""")
	Optional<Long> startBuild(Long userId, Instant now, Instant staleBefore);

	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = "UPDATE spotify_connections SET build_started_at = NULL WHERE user_id = :userId")
	void finishBuild(Long userId);

}
