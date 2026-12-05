package dev.tylermartin.nmf.subscriptions;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {

	@Query("""
			SELECT s FROM Subscription s JOIN FETCH s.artist a
			WHERE s.user.id = :userId
			ORDER BY lower(a.name)
			""")
	List<Subscription> findAllForUser(Long userId);

	@Query("SELECT s FROM Subscription s JOIN FETCH s.artist WHERE s.user.id = :userId AND s.artist.id = :artistId")
	Optional<Subscription> findForUser(Long userId, Long artistId);

	@Transactional
	@Modifying(clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			INSERT INTO subscriptions (user_id, artist_id)
			VALUES (:userId, :artistId)
			ON CONFLICT (user_id, artist_id) DO NOTHING
			""")
	void insertIfAbsent(Long userId, Long artistId);

	@Transactional
	@Modifying
	@Query("DELETE FROM Subscription s WHERE s.user.id = :userId AND s.artist.spotifyId = :spotifyId")
	int deleteForUser(Long userId, String spotifyId);

}
