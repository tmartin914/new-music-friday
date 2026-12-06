package dev.tylermartin.nmf.jobs;

import dev.tylermartin.nmf.concerts.ConcertService;
import dev.tylermartin.nmf.email.Mailer;
import dev.tylermartin.nmf.email.WeeklyDigest;
import dev.tylermartin.nmf.users.User;
import dev.tylermartin.nmf.users.UserRepository;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Sends each subscriber this week's email and records it per run, so a retried run only emails the users who didn't
 * get one.
 */
@Service
class WeeklyEmails {

	private static final Logger log = LoggerFactory.getLogger(WeeklyEmails.class);

	private final EmailDeliveryRepository deliveries;
	private final UserRepository users;
	private final ConcertService concerts;
	private final PlaylistRebuilds playlists;
	private final WeeklyDigest digest;
	private final Mailer mailer;
	private final JobsProperties properties;

	WeeklyEmails(EmailDeliveryRepository deliveries, UserRepository users, ConcertService concerts,
			PlaylistRebuilds playlists, WeeklyDigest digest, Mailer mailer, JobsProperties properties) {
		this.deliveries = deliveries;
		this.users = users;
		this.concerts = concerts;
		this.playlists = playlists;
		this.digest = digest;
		this.mailer = mailer;
		this.properties = properties;
	}

	/** Returns how many emails failed. */
	int sendAll(Long runId, LocalDate runDate) {
		int failed = 0;
		for (User user : users.findEmailRecipients()) {
			if (deliveries.existsByJobRunIdAndUserIdAndStatus(runId, user.getId(), EmailDelivery.Status.SENT)) {
				continue;
			}
			int releaseCount = 0;
			List<ConcertService.Concert> shows;
			try {
				shows = concertsFor(user);
				WeeklyDigest.Email email = build(user, runDate, shows);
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

	/** Sends one user this week's email without recording it, so it doesn't count toward any run. */
	WeeklyDigest.Email sendTest(User user, LocalDate runDate) {
		WeeklyDigest.Email email = build(user, runDate, concertsFor(user));
		mailer.send(new Mailer.Message(user.getEmail(), "[Test] " + email.subject(), email.html(), email.text(),
				email.unsubscribeUrl()));
		return email;
	}

	private WeeklyDigest.Email build(User user, LocalDate runDate, List<ConcertService.Concert> shows) {
		return digest.build(user, runDate, properties.emailLookbackDays(), playlists.linkFor(user.getId()), shows);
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

}
