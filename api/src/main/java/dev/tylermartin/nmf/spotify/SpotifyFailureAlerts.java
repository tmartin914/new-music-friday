package dev.tylermartin.nmf.spotify;

import dev.tylermartin.nmf.email.Mailer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;

/**
 * Emails the admin about every failed Spotify call. The same failure (endpoint and status) is emailed at most once an
 * hour, so an outage during the weekly run sends one email per kind of failure rather than one per artist.
 */
@Component
class SpotifyFailureAlerts {

	static final Duration REPEAT_AFTER = Duration.ofHours(1);
	private static final Logger log = LoggerFactory.getLogger(SpotifyFailureAlerts.class);
	private static final int MAX_BODY_LENGTH = 500;

	private final Mailer mailer;
	private final TaskExecutor executor;
	private final Clock clock;
	private final Map<String, Instant> lastSent = new ConcurrentHashMap<>();

	SpotifyFailureAlerts(Mailer mailer, @Qualifier("applicationTaskExecutor") TaskExecutor executor, Clock clock) {
		this.mailer = mailer;
		this.executor = executor;
		this.clock = clock;
	}

	void failed(String endpoint, RuntimeException failure) {
		String kind = failure instanceof HttpStatusCodeException http ? "HTTP " + http.getStatusCode().value()
				: failure.getClass().getSimpleName();
		Instant now = clock.instant();
		AtomicBoolean send = new AtomicBoolean();
		lastSent.compute(endpoint + " " + kind, (key, last) -> {
			if (last != null && last.isAfter(now.minus(REPEAT_AFTER))) {
				return last;
			}
			send.set(true);
			return now;
		});
		if (!send.get()) {
			log.warn("Spotify {} failed again ({}); already emailed within the hour", endpoint, kind);
			return;
		}
		String text = "A Spotify call failed.\n\nEndpoint: " + endpoint + "\nFailure: " + describe(failure) + "\nAt: "
				+ now + "\n\nRepeats of this failure in the next hour won't be emailed; the API logs have each one."
				+ "\nRate-limit pauses are on the Admin page.";
		executor.execute(() -> {
			try {
				mailer.sendToAdmin("Spotify " + endpoint + " failed: " + kind, text);
			}
			catch (RuntimeException e) {
				log.error("Could not email the admin about a Spotify failure on {}", endpoint, e);
			}
		});
	}

	private static String describe(RuntimeException failure) {
		if (failure instanceof HttpStatusCodeException http) {
			String body = http.getResponseBodyAsString();
			return http.getStatusCode() + (body.isBlank() ? ""
					: ": " + (body.length() <= MAX_BODY_LENGTH ? body : body.substring(0, MAX_BODY_LENGTH)));
		}
		return failure.getClass().getSimpleName() + ": " + failure.getMessage();
	}

}
