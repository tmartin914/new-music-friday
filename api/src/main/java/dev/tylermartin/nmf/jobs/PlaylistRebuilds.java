package dev.tylermartin.nmf.jobs;

import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.email.WeeklyDigest;
import dev.tylermartin.nmf.playlists.PlaylistService;
import dev.tylermartin.nmf.playlists.SpotifyConnected;
import dev.tylermartin.nmf.releases.ReleaseService;
import dev.tylermartin.nmf.releases.ReleaseService.RefreshResult;
import dev.tylermartin.nmf.users.User;
import java.time.Clock;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * When playlists get rebuilt: by the weekly run, right after a user connects Spotify, and when a user asks. A rebuild
 * fetches artists who have not been checked since Friday, then builds from what is stored.
 */
@Service
public class PlaylistRebuilds {

	private static final Logger log = LoggerFactory.getLogger(PlaylistRebuilds.class);

	private final PlaylistService playlists;
	private final ReleaseService releases;
	private final ArtistRepository artists;
	private final JobsProperties properties;
	private final Clock clock;
	private final TaskExecutor executor;

	public PlaylistRebuilds(PlaylistService playlists, ReleaseService releases, ArtistRepository artists,
			JobsProperties properties, Clock clock, @Qualifier("applicationTaskExecutor") TaskExecutor executor) {
		this.playlists = playlists;
		this.releases = releases;
		this.artists = artists;
		this.properties = properties;
		this.clock = clock;
		this.executor = executor;
	}

	public record Result(int built, int failed) {
	}

	/** A user's playlist failing doesn't fail the run; their email just goes out without the playlist link. */
	Result rebuildAll(LocalDate runDate) {
		int built = 0;
		int failed = 0;
		for (Long userId : playlists.connectedUserIds()) {
			try {
				rebuild(userId, runDate);
				built++;
			}
			catch (PlaylistService.BuildInProgressException e) {
				log.info("Playlist for user {} is already being rebuilt; leaving it to that build", userId);
				built++;
			}
			catch (RuntimeException e) {
				failed++;
				log.warn("Playlist for user {} failed", userId, e);
			}
		}
		return new Result(built, failed);
	}

	/** Rebuilds the user's playlist if they connected Spotify and builds aren't paused for them. */
	void rebuildIfConnected(Long userId, LocalDate runDate) {
		if (playlists.connectedUserIds().contains(userId)) {
			rebuild(userId, runDate);
		}
	}

	/** Null if the user has no playlist. */
	WeeklyDigest.PlaylistLink linkFor(Long userId) {
		return playlists.current(userId)
			.map(playlist -> new WeeklyDigest.PlaylistLink(playlist.url(), playlist.trackCount()))
			.orElse(null);
	}

	/**
	 * Starts rebuilding a user's playlist in the background at their request. Throws if they rebuilt it within the
	 * cooldown or a build is already running.
	 */
	public void rebuildNow(User user, boolean admin) {
		playlists.startManualBuild(user.getId(), admin);
		executor.execute(() -> buildWithLease(user.getId()));
	}

	/** Builds a newly connected user's playlist straight away rather than making them wait for Friday. */
	@TransactionalEventListener
	void onSpotifyConnected(SpotifyConnected event) {
		if (playlists.buildsEnabled(event.userId()) && playlists.tryLease(event.userId())) {
			executor.execute(() -> buildWithLease(event.userId()));
		}
	}

	void rebuild(Long userId, LocalDate runDate) {
		refreshStale(userId, runDate);
		playlists.build(userId, properties.releasesSince(runDate), runDate);
	}

	private void buildWithLease(Long userId) {
		try {
			LocalDate runDate = properties.today(clock);
			refreshStale(userId, runDate);
			var playlist = playlists.buildWithLease(userId, properties.releasesSince(runDate), runDate);
			log.info("Built playlist for user {} ({} tracks)", userId, playlist.trackCount());
		}
		catch (RuntimeException e) {
			log.warn("Could not build playlist for user {}", userId, e);
		}
		finally {
			playlists.releaseLease(userId);
		}
	}

	/**
	 * Fetches this user's artists whose releases are older than the most recent Friday. A failure is recorded on the
	 * connection and rethrown, so the playlist is not replaced from a partial fetch.
	 */
	private void refreshStale(Long userId, LocalDate runDate) {
		RefreshResult result = releases.refresh(artists.findAllForUser(userId), properties.releasesSince(runDate),
				properties.startOfDay(properties.latestFriday(runDate)));
		if (result.rateLimited() || result.artistFailures() > 0) {
			String message = result.rateLimited()
					? "Spotify is limiting album lookups right now, so the playlist wasn't updated"
					: "Could not fetch releases for every artist, so the playlist wasn't updated";
			playlists.recordBuildFailure(userId, message);
			throw new IllegalStateException(message);
		}
	}

}
