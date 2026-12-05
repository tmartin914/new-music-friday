package dev.tylermartin.nmf.artists;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface ArtistRepository extends JpaRepository<Artist, Long> {

	Optional<Artist> findBySpotifyId(String spotifyId);

	@Query("SELECT a FROM Artist a WHERE EXISTS (SELECT 1 FROM Subscription s WHERE s.artist = a) ORDER BY a.name")
	List<Artist> findAllWithSubscribers();

	@Query("SELECT s.artist FROM Subscription s WHERE s.user.id = :userId ORDER BY s.artist.name")
	List<Artist> findAllForUser(Long userId);

	@Transactional
	@Modifying(clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			INSERT INTO artists (spotify_id, name, image_url)
			VALUES (:spotifyId, :name, :imageUrl)
			ON CONFLICT (spotify_id) DO UPDATE
			    SET name = EXCLUDED.name, image_url = EXCLUDED.image_url, updated_at = now()
			    WHERE artists.name IS DISTINCT FROM EXCLUDED.name
			       OR artists.image_url IS DISTINCT FROM EXCLUDED.image_url
			""")
	void upsert(String spotifyId, String name, String imageUrl);

	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = "UPDATE artists SET releases_checked_at = :at WHERE id = :id")
	void markReleasesChecked(Long id, Instant at);

}
