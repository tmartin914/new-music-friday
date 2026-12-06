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

	/**
	 * Followed artists whose releases weren't checked around their latest follow (within {@code skipSeconds} before
	 * it, or any time after), most recently followed first. A follow normally checks them; this finds the ones it
	 * couldn't.
	 */
	@Query(nativeQuery = true, value = """
			SELECT a.* FROM artists a
			JOIN (SELECT artist_id, max(created_at) AS followed_at FROM subscriptions GROUP BY artist_id) s
			    ON s.artist_id = a.id
			WHERE a.releases_checked_at IS NULL
			   OR a.releases_checked_at < s.followed_at - make_interval(secs => :skipSeconds)
			ORDER BY s.followed_at DESC
			LIMIT :limit
			""")
	List<Artist> findUncheckedSinceFollowed(long skipSeconds, int limit);

	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = "UPDATE artists SET releases_checked_at = :at WHERE id = :id")
	void markReleasesChecked(Long id, Instant at);

}
