package dev.tylermartin.nmf.jobs;

import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.artists.ArtistSearchCache;
import dev.tylermartin.nmf.limits.UsageLimits;
import dev.tylermartin.nmf.concerts.ConcertService;
import dev.tylermartin.nmf.email.Mailer;
import dev.tylermartin.nmf.email.WeeklyDigest;
import dev.tylermartin.nmf.playlists.PlaylistService;
import dev.tylermartin.nmf.playlists.SpotifyConnected;
import dev.tylermartin.nmf.releases.ReleaseService;
import dev.tylermartin.nmf.releases.ReleaseService.RefreshResult;
import dev.tylermartin.nmf.subscriptions.ArtistFollowed;
import dev.tylermartin.nmf.users.User;
import dev.tylermartin.nmf.users.UserRepository;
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
import org.springframework.transaction.event.TransactionalEventListener;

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
	private final EmailDeliveryRepository deliveries;
	private final ArtistRepository artists;
	private final UserRepository users;
	private final ReleaseService releaseService;
	private final PlaylistService playlists;
	private final ConcertService concerts;
	private final WeeklyDigest digest;
	private final Mailer mailer;
	private final JobsProperties properties;
	private final Clock clock;
	private final TaskExecutor executor;
	private final UsageLimits limits;
	private final ArtistSearchCache searchCache;

	public WeeklyJob(JobRunRepository jobRuns, EmailDeliveryRepository deliveries, ArtistRepository artists,
			UserRepository users, ReleaseService releaseService, PlaylistService playlists, ConcertService concerts,
			WeeklyDigest digest, Mailer mailer, JobsProperties properties, Clock clock,
			@Qualifier("applicationTaskExecutor") TaskExecutor executor, UsageLimits limits,
			ArtistSearchCache searchCache) {
		this.limits = limits;
		this.searchCache = searchCache;
		this.jobRuns = jobRuns;
		this.deliveries = deliveries;
		this.artists = artists;
		this.users = users;
		this.releaseService = releaseService;
		this.playlists = playlists;
		this.concerts = concerts;
		this.digest = digest;
		this.mailer = mailer;
		this.properties = properties;
		this.clock = clock;
		this.executor = executor;
	}

	private record PlaylistResult(int built, int failed) {
	}

	public LocalDate today() {
		return LocalDate.now(clock.withZone(properties.zone()));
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
		if (playlists.connectedUserIds().contains(user.getId())) {
			buildPlaylist(user.getId(), runDate);
		}
		WeeklyDigest.Email email = digest.build(user, runDate, properties.emailLookbackDays(), playlistLink(user.getId()),
				concertsFor(user));
		mailer.send(new Mailer.Message(user.getEmail(), "[Test] " + email.subject(), email.html(), email.text(),
				email.unsubscribeUrl()));
		return email;
	}

	/** Builds a newly connected user's playlist straight away rather than making them wait for Friday. */
	@TransactionalEventListener
	void onSpotifyConnected(SpotifyConnected event) {
		if (playlists.buildsEnabled(event.userId()) && playlists.tryLease(event.userId())) {
			executor.execute(() -> buildWithLease(event.userId()));
		}
	}

	/** Fetches a newly followed artist's recent releases (and shows) so they show up before the next weekly run. */
	@EventListener
	void onArtistFollowed(ArtistFollowed event) {
		executor.execute(() -> artists.findById(event.artistId()).ifPresent(artist -> {
			RefreshResult refresh = releaseService.refresh(List.of(artist),
					today().minusDays(properties.releaseLookbackDays()), ArtistFollowed.REFRESH_SKIP);
			if (refresh.artistFailures() > 0) {
				log.info("Releases for newly followed {} will be fetched by the follow catch-up or the weekly run",
						artist.getName());
			}
			if (concerts.isWanted()) {
				concerts.refresh(List.of(artist));
			}
		}));
	}

	/**
	 * Null when shows don't apply (flag off or no zip) or couldn't be looked up: shows aren't essential to the email,
	 * so a failure leaves the section out rather than failing it.
	 */
	private List<ConcertService.Concert> concertsFor(User user) {
		if (user.getZip() == null || !concerts.isEnabledFor(user)) {
			return null;
		}
		try {
			return concerts.upcomingFor(user, true);
		}
		catch (RuntimeException e) {
			log.warn("Could not look up shows for user {}", user.getId(), e);
			return null;
		}
	}

	/**
	 * Starts rebuilding a user's playlist in the background at their request. Throws if they rebuilt it within the
	 * cooldown or a build is already running.
	 */
	public void updatePlaylistNow(User user, boolean admin) {
		playlists.startManualBuild(user.getId(), admin);
		executor.execute(() -> buildWithLease(user.getId()));
	}

	/**
	 * Rebuilds from releases already stored. Checking artists for new releases is left to the weekly run and to
	 * follows, because Spotify's quota for that endpoint is small.
	 */
	private void buildWithLease(Long userId) {
		try {
			LocalDate runDate = today();
			var playlist = playlists.buildWithLease(userId, runDate.minusDays(properties.releaseLookbackDays()), runDate);
			log.info("Built playlist for user {} ({} tracks)", userId, playlist.trackCount());
		}
		catch (RuntimeException e) {
			log.warn("Could not build playlist for user {}", userId, e);
		}
		finally {
			playlists.releaseLease(userId);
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

	void run(Long runId, LocalDate runDate) {
		log.info("Weekly run {} for {} started", runId, runDate);
		RefreshResult refresh = new RefreshResult(0, 0, 0, false);
		PlaylistResult playlistResult = new PlaylistResult(0, 0);
		try {
			refresh = releaseService.refresh(artists.findAllWithSubscribers(),
					runDate.minusDays(properties.releaseLookbackDays()), WEEKLY_REFRESH_SKIP);
			if (refresh.rateLimited()) {
				throw new IllegalStateException("Spotify rate limit stopped the release refresh after "
						+ (refresh.artistsChecked() - refresh.artistFailures()) + " of " + refresh.artistsChecked()
						+ " artists; retry later (artists already checked are skipped)");
			}
			if (refresh.allFailed()) {
				throw new IllegalStateException("Could not fetch releases for any artist from Spotify");
			}
			playlistResult = buildPlaylists(runDate);
			if (concerts.isWanted()) {
				try {
					concerts.refresh(artists.findAllWithSubscribers());
				}
				catch (RuntimeException e) {
					log.warn("Concert refresh failed; emails will use the shows already stored", e);
				}
			}
			int failedEmails = sendEmails(runId, runDate);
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

	/** A user's playlist failing doesn't fail the run; their email just goes out without the playlist link. */
	private PlaylistResult buildPlaylists(LocalDate runDate) {
		int built = 0;
		int failed = 0;
		for (Long userId : playlists.connectedUserIds()) {
			try {
				buildPlaylist(userId, runDate);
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
		return new PlaylistResult(built, failed);
	}

	private void buildPlaylist(Long userId, LocalDate runDate) {
		playlists.build(userId, runDate.minusDays(properties.releaseLookbackDays()), runDate);
	}

	private WeeklyDigest.PlaylistLink playlistLink(Long userId) {
		return playlists.current(userId)
			.map(playlist -> new WeeklyDigest.PlaylistLink(playlist.url(), playlist.trackCount()))
			.orElse(null);
	}

	/** Returns how many emails failed. */
	private int sendEmails(Long runId, LocalDate runDate) {
		int failed = 0;
		for (User user : users.findEmailRecipients()) {
			if (deliveries.existsByJobRunIdAndUserIdAndStatus(runId, user.getId(), EmailDelivery.Status.SENT)) {
				continue;
			}
			int releaseCount = 0;
			List<ConcertService.Concert> shows;
			try {
				shows = concertsFor(user);
				WeeklyDigest.Email email = digest.build(user, runDate, properties.emailLookbackDays(),
						playlistLink(user.getId()), shows);
				releaseCount = email.releaseCount();
				mailer.send(new Mailer.Message(user.getEmail(), email.subject(), email.html(), email.text(),
						email.unsubscribeUrl()));
			}
			catch (RuntimeException e) {
				failed++;
				log.warn("Weekly email to user {} failed", user.getId(), e);
				deliveries.record(runId, user.getId(), EmailDelivery.Status.FAILED.name(), releaseCount,
						String.valueOf(e.getMessage()));
				continue;
			}
			recordSent(runId, user, releaseCount);
			if (shows != null) {
				markAnnounced(user, shows);
			}
		}
		return failed;
	}

	/** Once an email is sent it must never be recorded as failed, or a retried run would send it again. */
	private void recordSent(Long runId, User user, int releaseCount) {
		try {
			deliveries.record(runId, user.getId(), EmailDelivery.Status.SENT.name(), releaseCount, null);
		}
		catch (RuntimeException e) {
			log.error("Weekly email to user {} was sent but not recorded; a retried run would send it again",
					user.getId(), e);
		}
	}

	private void markAnnounced(User user, List<ConcertService.Concert> shows) {
		try {
			concerts.markAnnounced(user.getId(), shows);
		}
		catch (RuntimeException e) {
			log.warn("Could not record shows emailed to user {}; next week's email may repeat them", user.getId(), e);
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
