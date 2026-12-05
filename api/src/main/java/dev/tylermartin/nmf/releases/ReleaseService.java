package dev.tylermartin.nmf.releases;

import dev.tylermartin.nmf.artists.Artist;
import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.spotify.SpotifyAlbum;
import dev.tylermartin.nmf.spotify.SpotifyClient;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ReleaseService {

	private static final Logger log = LoggerFactory.getLogger(ReleaseService.class);

	private final SpotifyClient spotify;
	private final ReleaseRepository releases;
	private final ReleaseArtistRepository releaseArtists;
	private final ArtistRepository artists;
	private final TransactionTemplate transaction;

	public ReleaseService(SpotifyClient spotify, ReleaseRepository releases, ReleaseArtistRepository releaseArtists,
			ArtistRepository artists, TransactionTemplate transaction) {
		this.spotify = spotify;
		this.releases = releases;
		this.releaseArtists = releaseArtists;
		this.artists = artists;
		this.transaction = transaction;
	}

	public record RefreshResult(int artistsChecked, int artistFailures, int releasesSeen) {

		public boolean allFailed() {
			return artistsChecked > 0 && artistFailures == artistsChecked;
		}

	}

	/** Fetches each artist's releases since {@code since} from Spotify and stores them. One artist failing doesn't stop the rest. */
	public RefreshResult refresh(List<Artist> artistsToCheck, LocalDate since) {
		int failures = 0;
		int seen = 0;
		for (Artist artist : artistsToCheck) {
			try {
				List<SpotifyAlbum> albums = spotify.albumsReleasedSince(artist.getSpotifyId(), since);
				for (SpotifyAlbum album : albums) {
					if (album.releaseDay().isPresent()) {
						transaction.executeWithoutResult(status -> store(artist, album));
						seen++;
					}
				}
			}
			catch (RuntimeException e) {
				failures++;
				log.warn("Could not refresh releases for {} ({})", artist.getName(), artist.getSpotifyId(), e);
			}
		}
		return new RefreshResult(artistsToCheck.size(), failures, seen);
	}

	private void store(Artist artist, SpotifyAlbum album) {
		Release release = releases.findBySpotifyAlbumId(album.id()).orElseGet(() -> new Release(album.id()));
		release.update(album.name(), ReleaseType.of(album.albumType(), album.totalTracks()), album.totalTracks(),
				album.releaseDay().orElseThrow(), album.imageUrl(),
				album.artists().stream().map(SpotifyAlbum.ArtistRef::name).toList());
		release = releases.save(release);

		var id = new ReleaseArtist.Id(release.getId(), artist.getId());
		if (!releaseArtists.existsById(id)) {
			releaseArtists.save(new ReleaseArtist(release, artists.getReferenceById(artist.getId()),
					album.creditPosition(artist.getSpotifyId())));
		}
	}

}
