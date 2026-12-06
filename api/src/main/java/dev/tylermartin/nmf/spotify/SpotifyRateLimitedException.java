package dev.tylermartin.nmf.spotify;

import java.time.Duration;

/** Spotify asked us to back off an endpoint for longer than is worth waiting inline. That endpoint fails fast until then. */
public class SpotifyRateLimitedException extends SpotifyException {

	private final String endpoint;
	private final Duration retryAfter;

	public SpotifyRateLimitedException(String endpoint, Duration retryAfter, Throwable cause) {
		super("Spotify rate limit hit (" + endpoint + "); try again in " + describe(retryAfter),
				"Spotify is limiting our requests right now, so that didn't go through. We've been notified. Try again in "
						+ describe(retryAfter) + ".",
				cause);
		this.endpoint = endpoint;
		this.retryAfter = retryAfter;
	}

	public String getEndpoint() {
		return endpoint;
	}

	public Duration getRetryAfter() {
		return retryAfter;
	}

	private static String describe(Duration duration) {
		long minutes = (duration.toSeconds() + 59) / 60;
		if (minutes >= 120) {
			return "about " + Math.round(minutes / 60.0) + " hours";
		}
		return minutes <= 1 ? "a minute" : minutes + " minutes";
	}

}
