package dev.tylermartin.nmf.jobs;

import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.artists.ArtistSearchCache;
import dev.tylermartin.nmf.limits.UsageLimits;
import dev.tylermartin.nmf.concerts.ConcertService;
import dev.tylermartin.nmf.email.Mailer;
import dev.tylermartin.nmf.email.WeeklyDigest;
import dev.tylermartin.nmf.releases.ReleaseService;
import dev.tylermartin.nmf.releases.ReleaseService.RefreshResult;
import dev.tylermartin.nmf.subscriptions.ArtistFollowed;
import dev.tylermartin.nmf.users.User;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;

/**
 * The Friday run: refresh releases for every followed artist (each fetched once, however many followers), rebuild
 * connected users' Spotify playlists, then email each subscriber. Idempotent per run date: a retry after success does
 * nothing, and a retry after a partial failure only emails the users who didn't get one. Playlist rebuilds are
 * idempotent, so a retry simply rebuilds them again.
 */
@Service
public class WeeklyJob {

	private static final Logger log = LoggerFactory.getLogger(WeeklyJob.class);
	/** Lets a retried run skip artists the failed attempt already checked. */
	private static final Duration WEEKLY_REFRESH_SKIP = Duration.ofHours(1);

	private final JobRunRepository jobRuns;
	private final ArtistRepository artists;
	private final ReleaseService releaseService;
	private final PlaylistRebuilds playlists;
	private final ConcertService concerts;
	private final WeeklyEmails emails;
	private final Mailer mailer;
	private final JobsProperties properties;
	private final Clock clock;
	private final TaskExecutor executor;
	private final UsageLimits limits;
	private final ArtistSearchCache searchCache;

	WeeklyJob(JobRunRepository jobRuns, ArtistRepository artists, ReleaseService releaseService,
			PlaylistRebuilds playlists, ConcertService concerts, WeeklyEmails emails, Mailer mailer,
			JobsProperties properties, Clock clock, @Qualifier("applicationTaskExecutor") TaskExecutor executor,
			UsageLimits limits, ArtistSearchCache searchCache) {
		this.jobRuns = jobRuns;
		this.artists = artists;
		this.releaseService = releaseService;
		this.playlists = playlists;
		this.concerts = concerts;
		this.emails = emails;
		this.mailer = mailer;
		this.properties = properties;
		this.clock = clock;
		this.executor = executor;
		this.limits = limits;
		this.searchCache = searchCache;
	}

	public LocalDate today() {
		return properties.today(clock);
	}

	/** Claims today's run and starts it in the background; empty if today's run already succeeded or is in progress. */
	public Optional<Long> start() {
		LocalDate runDate = today();
		Optional<Long> runId = jobRuns.claim(runDate);
		runId.ifPresent(id -> executor.execute(() -> run(id, runDate)));
		return runId;
	}

	/**
	 * Rebuilds one user's playlist if they connected Spotify and sends them this week's email from releases already
	 * stored, without touching run history. For admins to preview.
	 */
	public WeeklyDigest.Email sendTest(User user) {
		LocalDate runDate = today();
		playlists.rebuildIfConnected(user.getId(), runDate);
		return emails.sendTest(user, runDate);
	}

	/** Fetches a newly followed artist's recent releases (and shows) so they show up before the next weekly run. */
	@EventListener
	void onArtistFollowed(ArtistFollowed event) {
		executor.execute(() -> artists.findById(event.artistId()).ifPresent(artist -> {
			RefreshResult refresh = releaseService.refresh(List.of(artist), properties.releasesSince(today()),
					ArtistFollowed.REFRESH_SKIP);
			if (refresh.artistFailures() > 0) {
				log.info("Releases for newly followed {} will be fetched by the follow catch-up or the weekly run",
						artist.getName());
			}
			if (concerts.isWanted()) {
				concerts.refresh(List.of(artist));
			}
		}));
	}

	void run(Long runId, LocalDate runDate) {
		log.info("Weekly run {} for {} started", runId, runDate);
		RefreshResult refresh = new RefreshResult(0, 0, 0, false);
		PlaylistRebuilds.Result playlistResult = new PlaylistRebuilds.Result(0, 0);
		try {
			refresh = releaseService.refresh(artists.findAllWithSubscribers(), properties.releasesSince(runDate),
					WEEKLY_REFRESH_SKIP);
			if (refresh.rateLimited()) {
				throw new IllegalStateException("Spotify rate limit stopped the release refresh after "
						+ (refresh.artistsChecked() - refresh.artistFailures()) + " of " + refresh.artistsChecked()
						+ " artists; retry later (artists already checked are skipped)");
			}
			if (refresh.allFailed()) {
				throw new IllegalStateException("Could not fetch releases for any artist from Spotify");
			}
			playlistResult = playlists.rebuildAll(runDate);
			if (concerts.isWanted()) {
				try {
					concerts.refresh(artists.findAllWithSubscribers());
				}
				catch (RuntimeException e) {
					log.warn("Concert refresh failed; emails will use the shows already stored", e);
				}
			}
			int failedEmails = emails.sendAll(runId, runDate);
			JobRun.Status status = failedEmails == 0 ? JobRun.Status.SUCCEEDED : JobRun.Status.FAILED;
			String error = failedEmails == 0 ? null : failedEmails + " email(s) failed; retry the run to resend them";
			jobRuns.finish(runId, status.name(), refresh.artistsChecked(), refresh.artistFailures(),
					playlistResult.built(), playlistResult.failed(), error);
			log.info("Weekly run {} finished: {} ({} artists, {} failed; {} playlists, {} failed)", runId, status,
					refresh.artistsChecked(), refresh.artistFailures(), playlistResult.built(), playlistResult.failed());
			if (status == JobRun.Status.FAILED) {
				alertAdmin(runDate, error);
			}
			pruneHousekeeping();
		}
		catch (RuntimeException e) {
			log.error("Weekly run {} failed", runId, e);
			jobRuns.finish(runId, JobRun.Status.FAILED.name(), refresh.artistsChecked(), refresh.artistFailures(),
					playlistResult.built(), playlistResult.failed(), String.valueOf(e.getMessage()));
			alertAdmin(runDate, String.valueOf(e.getMessage()));
		}
	}

	private void pruneHousekeeping() {
		try {
			log.info("Pruned {} usage events and {} cached searches", limits.prune(), searchCache.prune());
		}
		catch (RuntimeException e) {
			log.warn("Pruning usage events and cached searches failed", e);
		}
	}

	private void alertAdmin(LocalDate runDate, String error) {
		try {
			mailer.sendToAdmin("New Music Friday run failed (" + runDate + ")",
					"The weekly run for " + runDate + " failed:\n\n" + error
							+ "\n\nRetrying POST /internal/jobs/weekly is safe: users who already got an email won't get another.");
		}
		catch (RuntimeException e) {
			log.error("Could not send failure alert", e);
		}
	}

}
