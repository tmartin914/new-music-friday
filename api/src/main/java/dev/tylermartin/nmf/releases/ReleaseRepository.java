package dev.tylermartin.nmf.releases;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReleaseRepository extends JpaRepository<Release, Long> {

	Optional<Release> findBySpotifyAlbumId(String spotifyAlbumId);

}
