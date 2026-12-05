package dev.tylermartin.nmf.releases;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReleaseArtistRepository extends JpaRepository<ReleaseArtist, ReleaseArtist.Id> {

	/** Releases dated in (since, until] credited to any artist the user follows; one row per release and followed artist. */
	@Query("""
			SELECT ra FROM ReleaseArtist ra JOIN FETCH ra.release r JOIN FETCH ra.artist a
			WHERE r.releaseDate > :since AND r.releaseDate <= :until
			  AND a.id IN (SELECT s.artist.id FROM Subscription s WHERE s.user.id = :userId)
			""")
	List<ReleaseArtist> findForUser(Long userId, LocalDate since, LocalDate until);

}
