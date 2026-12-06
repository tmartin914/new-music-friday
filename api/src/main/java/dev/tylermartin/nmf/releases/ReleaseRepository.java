package dev.tylermartin.nmf.releases;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface ReleaseRepository extends JpaRepository<Release, Long> {

	Optional<Release> findBySpotifyAlbumId(String spotifyAlbumId);

	/** @param artistSpotifyIds comma-separated (Spotify IDs never contain commas) */
	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			INSERT INTO release_tracks (release_id, spotify_uri, name, artist_spotify_ids, disc_number, track_number)
			VALUES (:releaseId, :spotifyUri, :name, string_to_array(:artistSpotifyIds, ','), :discNumber, :trackNumber)
			ON CONFLICT (release_id, spotify_uri) DO NOTHING
			""")
	void insertTrack(Long releaseId, String spotifyUri, String name, String artistSpotifyIds, int discNumber,
			int trackNumber);

	/** The user's artists' releases dated in (since, until] whose tracks were never fetched. */
	@Query(nativeQuery = true, value = """
			SELECT r.* FROM releases r
			WHERE r.tracks_fetched_at IS NULL AND r.release_date > :since AND r.release_date <= :until
			  AND EXISTS (
			      SELECT 1 FROM release_artists ra JOIN subscriptions s ON s.artist_id = ra.artist_id
			      WHERE ra.release_id = r.id AND s.user_id = :userId)
			ORDER BY r.release_date DESC
			""")
	List<Release> findMissingTracks(Long userId, LocalDate since, LocalDate until);

	/**
	 * Track URIs for a user's playlist: tracks from releases dated in (since, until] that credit any artist the user
	 * follows, newest release first. A single that later lands on an album gets a new URI, so tracks are also
	 * deduplicated by title + artists, keeping the earliest release.
	 */
	@Query(nativeQuery = true, value = """
			SELECT spotify_uri FROM (
			    SELECT DISTINCT ON (lower(btrim(t.name)), artist_key)
			           t.spotify_uri, r.release_date, r.id AS release_id, t.disc_number, t.track_number
			    FROM release_tracks t
			    JOIN releases r ON r.id = t.release_id
			    CROSS JOIN LATERAL (
			        SELECT array_to_string(ARRAY(SELECT unnest(t.artist_spotify_ids) ORDER BY 1), ',') AS artist_key
			    ) k
			    WHERE r.release_date > :since AND r.release_date <= :until
			      AND t.artist_spotify_ids && ARRAY(
			          SELECT a.spotify_id FROM subscriptions s JOIN artists a ON a.id = s.artist_id
			          WHERE s.user_id = :userId)
			    ORDER BY lower(btrim(t.name)), artist_key, r.release_date, r.id
			) tracks
			ORDER BY release_date DESC, release_id, disc_number, track_number
			""")
	List<String> findPlaylistTrackUris(Long userId, LocalDate since, LocalDate until);

}
