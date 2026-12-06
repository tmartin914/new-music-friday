package dev.tylermartin.nmf.jobs;

import dev.tylermartin.nmf.artists.Artist;
import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.releases.ReleaseService;
import dev.tylermartin.nmf.releases.ReleaseService.RefreshResult;
import dev.tylermartin.nmf.spotify.SpotifyClient;
import dev.tylermartin.nmf.spotify.SpotifyQuota;
import dev.tylermartin.nmf.subscriptions.ArtistFollowed;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Checks releases for artists whose follow couldn't, usually because Spotify had paused album lookups. The scheduler
 * calls it every few hours; each call checks a few artists and does nothing while the pause lasts.
 */
@Service
public class FollowCatchUp {

	private static final Logger log = LoggerFactory.getLogger(FollowCatchUp.class);
	/** Each artist costs at least two album lookups, and Spotify locks that endpoint for a day after about 80. */
	private static final int ARTISTS_PER_CALL = 5;
	/** The Friday run checks every artist, so the days before it leave the album quota for it. */
	private static final Set<DayOfWeek> QUIET_DAYS = Set.of(DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);

	private final ArtistRepository artists;
	private final ReleaseService releases;
	private final SpotifyQuota quota;
	private final JobsProperties properties;
	private final Clock clock;

	public FollowCatchUp(ArtistRepository artists, ReleaseService releases, SpotifyQuota quota,
			JobsProperties properties, Clock clock) {
		this.artists = artists;
		this.releases = releases;
		this.quota = quota;
		this.properties = properties;
		this.clock = clock;
	}

	/** @param skipped why nothing was checked, or null if it ran */
	public record Result(int artistsChecked, int artistFailures, String skipped) {
	}

	public Result run() {
		LocalDate today = LocalDate.now(clock.withZone(properties.zone()));
		if (QUIET_DAYS.contains(today.getDayOfWeek())) {
			return new Result(0, 0, "The Friday run will check these artists");
		}
		if (quota.pausedUntil(SpotifyClient.ARTIST_ALBUMS).isPresent()) {
			return new Result(0, 0, "Spotify has paused album lookups");
		}
		List<Artist> unchecked = artists.findUncheckedSinceFollowed(ArtistFollowed.REFRESH_SKIP.toSeconds(),
				ARTISTS_PER_CALL);
		if (unchecked.isEmpty()) {
			return new Result(0, 0, null);
		}
		RefreshResult refresh = releases.refresh(unchecked, today.minusDays(properties.releaseLookbackDays()),
				ArtistFollowed.REFRESH_SKIP);
		log.info("Caught up on {} followed artists ({} failed)", refresh.artistsChecked(), refresh.artistFailures());
		return new Result(refresh.artistsChecked(), refresh.artistFailures(), null);
	}

}
