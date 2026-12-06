package dev.tylermartin.nmf.spotify;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** HTTP plumbing shared by the app-level and user-level Spotify clients. */
@Component
class SpotifyHttp {

	private static final int MAX_ATTEMPTS = 3;
	private static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(30);

	private final RestClient api;
	private final RestClient accounts;
	private final SpotifyQuota quota;
	private final SpotifyFailureAlerts alerts;

	SpotifyHttp(RestClient.Builder builder, SpotifyProperties properties, SpotifyQuota quota,
			SpotifyFailureAlerts alerts) {
		var requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
		requestFactory.setReadTimeout(Duration.ofSeconds(10));
		this.api = builder.clone().requestFactory(requestFactory).baseUrl(properties.apiUrl()).build();
		this.accounts = builder.clone().requestFactory(requestFactory).baseUrl(properties.accountsUrl()).build();
		this.quota = quota;
		this.alerts = alerts;
	}

	RestClient api() {
		return api;
	}

	RestClient accounts() {
		return accounts;
	}

	/** {@link #withRateLimitRetry(String, Supplier, boolean)} for calls where a 404 is a failure. */
	<T> T withRateLimitRetry(String endpoint, Supplier<T> request) {
		return withRateLimitRetry(endpoint, request, false);
	}

	/**
	 * Counts the call and waits out short 429 rate limits. A long one pauses just that endpoint until it passes, since
	 * calling during the penalty may extend it. Every failure emails the admin (except a 404 the caller expects) and
	 * propagates unchanged. A call refused because the endpoint is already paused isn't emailed again.
	 * @param endpoint a stable name for the Spotify endpoint, since Spotify's quotas are per endpoint
	 * @param notFoundExpected the caller treats a 404 as an answer (e.g. a deleted playlist), not a failure
	 */
	<T> T withRateLimitRetry(String endpoint, Supplier<T> request, boolean notFoundExpected) {
		quota.checkNotBlocked(endpoint);
		for (int attempt = 1;; attempt++) {
			quota.recordCall(endpoint);
			try {
				return request.get();
			}
			catch (HttpClientErrorException.TooManyRequests e) {
				Duration retryAfter = retryAfter(e);
				if (attempt >= MAX_ATTEMPTS || retryAfter.compareTo(MAX_RETRY_AFTER) > 0) {
					quota.block(endpoint, retryAfter, e.getResponseBodyAsString());
					alerts.failed(endpoint, e);
					throw new SpotifyRateLimitedException(endpoint, retryAfter, e);
				}
				sleep(retryAfter);
			}
			catch (HttpClientErrorException.NotFound e) {
				if (!notFoundExpected) {
					alerts.failed(endpoint, e);
				}
				throw e;
			}
			catch (RuntimeException e) {
				alerts.failed(endpoint, e);
				throw e;
			}
		}
	}

	private static Duration retryAfter(HttpClientErrorException e) {
		String header = e.getResponseHeaders() == null ? null : e.getResponseHeaders().getFirst("Retry-After");
		try {
			return Duration.ofSeconds(header == null ? 1 : Long.parseLong(header.trim()));
		}
		catch (NumberFormatException ignored) {
			return Duration.ofSeconds(1);
		}
	}

	private static void sleep(Duration duration) {
		try {
			Thread.sleep(duration);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new SpotifyException("Interrupted while waiting for Spotify rate limit", e);
		}
	}

}
