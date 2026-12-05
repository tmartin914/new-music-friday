package dev.tylermartin.nmf.jobs;

import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.email.Mailer;
import dev.tylermartin.nmf.email.WeeklyDigest;
import dev.tylermartin.nmf.releases.ReleaseService;
import dev.tylermartin.nmf.releases.ReleaseService.RefreshResult;
import dev.tylermartin.nmf.users.User;
import dev.tylermartin.nmf.users.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;

/**
 * The Friday run: refresh releases for every followed artist (each fetched once, however many followers), then email
 * each subscriber. Idempotent per run date: a retry after success does nothing, and a retry after a partial failure
 * only emails the users who didn't get one.
 */
@Service
public class WeeklyJob {

	private static final Logger log = LoggerFactory.getLogger(WeeklyJob.class);

	private final JobRunRepository jobRuns;
	private final EmailDeliveryRepository deliveries;
	private final ArtistRepository artists;
	private final UserRepository users;
	private final ReleaseService releaseService;
	private final WeeklyDigest digest;
	private final Mailer mailer;
	private final JobsProperties properties;
	private final Clock clock;
	private final TaskExecutor executor;

	public WeeklyJob(JobRunRepository jobRuns, EmailDeliveryRepository deliveries, ArtistRepository artists,
			UserRepository users, ReleaseService releaseService, WeeklyDigest digest, Mailer mailer,
			JobsProperties properties, Clock clock, @Qualifier("applicationTaskExecutor") TaskExecutor executor) {
		this.jobRuns = jobRuns;
		this.deliveries = deliveries;
		this.artists = artists;
		this.users = users;
		this.releaseService = releaseService;
		this.digest = digest;
		this.mailer = mailer;
		this.properties = properties;
		this.clock = clock;
		this.executor = executor;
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

	/** Sends this week's email to one user only, without touching run history. For admins to preview. */
	public WeeklyDigest.Email sendTest(User user) {
		LocalDate runDate = today();
		RefreshResult refresh = releaseService.refresh(artists.findAllForUser(user.getId()),
				runDate.minusDays(properties.releaseLookbackDays()));
		if (refresh.allFailed()) {
			throw new IllegalStateException("Could not fetch releases for any of your artists from Spotify");
		}
		WeeklyDigest.Email email = digest.build(user, runDate, properties.emailLookbackDays());
		mailer.send(new Mailer.Message(user.getEmail(), "[Test] " + email.subject(), email.html(), email.text(),
				email.unsubscribeUrl()));
		return email;
	}

	private void run(Long runId, LocalDate runDate) {
		log.info("Weekly run {} for {} started", runId, runDate);
		RefreshResult refresh = new RefreshResult(0, 0, 0);
		try {
			refresh = releaseService.refresh(artists.findAllWithSubscribers(),
					runDate.minusDays(properties.releaseLookbackDays()));
			if (refresh.allFailed()) {
				throw new IllegalStateException("Could not fetch releases for any artist from Spotify");
			}
			int failedEmails = sendEmails(runId, runDate);
			JobRun.Status status = failedEmails == 0 ? JobRun.Status.SUCCEEDED : JobRun.Status.FAILED;
			String error = failedEmails == 0 ? null : failedEmails + " email(s) failed; retry the run to resend them";
			jobRuns.finish(runId, status.name(), refresh.artistsChecked(), refresh.artistFailures(), error);
			log.info("Weekly run {} finished: {} ({} artists, {} failed)", runId, status, refresh.artistsChecked(),
					refresh.artistFailures());
			if (status == JobRun.Status.FAILED) {
				alertAdmin(runDate, error);
			}
		}
		catch (RuntimeException e) {
			log.error("Weekly run {} failed", runId, e);
			jobRuns.finish(runId, JobRun.Status.FAILED.name(), refresh.artistsChecked(), refresh.artistFailures(),
					String.valueOf(e.getMessage()));
			alertAdmin(runDate, String.valueOf(e.getMessage()));
		}
	}

	/** Returns how many emails failed. */
	private int sendEmails(Long runId, LocalDate runDate) {
		int failed = 0;
		for (User user : users.findEmailRecipients()) {
			if (deliveries.existsByJobRunIdAndUserIdAndStatus(runId, user.getId(), EmailDelivery.Status.SENT)) {
				continue;
			}
			int releaseCount = 0;
			try {
				WeeklyDigest.Email email = digest.build(user, runDate, properties.emailLookbackDays());
				releaseCount = email.releaseCount();
				mailer.send(new Mailer.Message(user.getEmail(), email.subject(), email.html(), email.text(),
						email.unsubscribeUrl()));
				deliveries.record(runId, user.getId(), EmailDelivery.Status.SENT.name(), releaseCount, null);
			}
			catch (RuntimeException e) {
				failed++;
				log.warn("Weekly email to user {} failed", user.getId(), e);
				deliveries.record(runId, user.getId(), EmailDelivery.Status.FAILED.name(), releaseCount,
						String.valueOf(e.getMessage()));
			}
		}
		return failed;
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
