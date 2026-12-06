package dev.tylermartin.nmf.releases;

import dev.tylermartin.nmf.artists.Artist;
import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.spotify.SpotifyAlbum;
import dev.tylermartin.nmf.spotify.SpotifyClient;
import dev.tylermartin.nmf.spotify.SpotifyRateLimitedException;
import dev.tylermartin.nmf.spotify.SpotifyTrack;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
	private final Clock clock;

	public ReleaseService(SpotifyClient spotify, ReleaseRepository releases, ReleaseArtistRepository releaseArtists,
			ArtistRepository artists, TransactionTemplate transaction, Clock clock) {
		this.spotify = spotify;
		this.releases = releases;
		this.releaseArtists = releaseArtists;
		this.artists = artists;
		this.transaction = transaction;
		this.clock = clock;
	}

	/** @param rateLimited whether Spotify's rate limit stopped the refresh before every artist was checked */
	public record RefreshResult(int artistsChecked, int artistFailures, int releasesSeen, boolean rateLimited) {

		public boolean allFailed() {
			return artistsChecked > 0 && artistFailures == artistsChecked;
		}

	}

	/**
	 * Fetches each artist's releases since {@code since} from Spotify and stores them, with each new release's tracks
	 * (fetched once per album). Artists checked within {@code skipIfCheckedWithin} are skipped. One artist failing
	 * doesn't stop the rest, but a rate limit does: the remaining artists count as failures. Spotify calls happen
	 * outside transactions.
	 */
	public RefreshResult refresh(List<Artist> artistsToCheck, LocalDate since, Duration skipIfCheckedWithin) {
		Instant freshAfter = clock.instant().minus(skipIfCheckedWithin);
		int failures = 0;
		int seen = 0;
		boolean rateLimited = false;
		for (int i = 0; i < artistsToCheck.size(); i++) {
			Artist artist = artistsToCheck.get(i);
			if (artist.getReleasesCheckedAt() != null && artist.getReleasesCheckedAt().isAfter(freshAfter)) {
				continue;
			}
			try {
				for (SpotifyAlbum album : spotify.albumsReleasedSince(artist.getSpotifyId(), since)) {
					if (album.releaseDay().isEmpty()) {
						continue;
					}
					Release release = transaction.execute(status -> store(artist, album));
					if (!release.hasTracks()) {
						List<SpotifyTrack> tracks = spotify.albumTracks(album.id());
						transaction.executeWithoutResult(status -> storeTracks(release.getId(), tracks));
					}
					seen++;
				}
				artists.markReleasesChecked(artist.getId(), clock.instant());
			}
			catch (SpotifyRateLimitedException e) {
				int remaining = artistsToCheck.size() - i;
				log.warn("Stopping release refresh: {} ({} artists not checked)", e.getBody().getDetail(), remaining);
				failures += remaining;
				rateLimited = true;
				break;
			}
			catch (RuntimeException e) {
				failures++;
				log.warn("Could not refresh releases for {} ({})", artist.getName(), artist.getSpotifyId(), e);
			}
		}
		return new RefreshResult(artistsToCheck.size(), failures, seen, rateLimited);
	}

	/**
	 * Fetches tracks for the user's releases stored without them, which happens when a refresh stops between storing a
	 * release and fetching its tracks. Best effort: stops at a rate limit and skips a release that fails.
	 */
	public void fetchMissingTracks(Long userId, LocalDate since, LocalDate until) {
		for (Release release : releases.findMissingTracks(userId, since, until)) {
			try {
				List<SpotifyTrack> tracks = spotify.albumTracks(release.getSpotifyAlbumId());
				transaction.executeWithoutResult(status -> storeTracks(release.getId(), tracks));
			}
			catch (SpotifyRateLimitedException e) {
				log.warn("Stopping missing-track fetch: {}", e.getBody().getDetail());
				return;
			}
			catch (RuntimeException e) {
				log.warn("Could not fetch tracks for release {} ({})", release.getId(), release.getName(), e);
			}
		}
	}

	public List<String> playlistTrackUris(Long userId, LocalDate since, LocalDate until) {
		return releases.findPlaylistTrackUris(userId, since, until);
	}

	private Release store(Artist artist, SpotifyAlbum album) {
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
		return release;
	}

	private void storeTracks(Long releaseId, List<SpotifyTrack> tracks) {
		for (SpotifyTrack track : tracks) {
			releases.insertTrack(releaseId, track.uri(), track.name(), String.join(",", track.artistIds()),
					track.discNumber(), track.trackNumber());
		}
		releases.findById(releaseId).orElseThrow().markTracksFetched();
	}

}
