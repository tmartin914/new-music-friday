package dev.tylermartin.nmf.spotify;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Per-endpoint call counts and rate-limit pauses, persisted so they survive restarts. Bookkeeping failures are logged
 * and never fail the Spotify call itself.
 */
@Component
public class SpotifyQuota {

	public record Pause(String endpoint, Instant until, String reason) {
	}

	/** @param day UTC date */
	public record DailyCalls(LocalDate day, String endpoint, int calls, int rateLimited) {
	}

	public List<Pause> activePauses() {
		return jdbc.sql("SELECT endpoint, blocked_until, reason FROM spotify_rate_limits WHERE blocked_until > now() ORDER BY endpoint")
			.query((rs, row) -> new Pause(rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3)))
			.list();
	}

	/** Per-endpoint call counts for the last {@code days} days, newest first. */
	public List<DailyCalls> recentCalls(int days) {
		return jdbc.sql("""
				SELECT day, endpoint, calls, rate_limited FROM spotify_call_counts
				WHERE day > :since ORDER BY day DESC, endpoint
				""")
			.param("since", LocalDate.now(clock.withZone(ZoneOffset.UTC)).minusDays(days))
			.query((rs, row) -> new DailyCalls(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getInt(3), rs.getInt(4)))
			.list();
	}

	private static final Logger log = LoggerFactory.getLogger(SpotifyQuota.class);
	private static final int MAX_REASON_LENGTH = 300;

	private final JdbcClient jdbc;
	private final Clock clock;
	private final Map<String, Instant> blockedUntil = new ConcurrentHashMap<>();
	private volatile boolean loaded;

	SpotifyQuota(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** When the endpoint's rate-limit pause ends, if it's paused now. */
	public Optional<Instant> pausedUntil(String endpoint) {
		loadOnce();
		Instant until = blockedUntil.get(endpoint);
		return until != null && clock.instant().isBefore(until) ? Optional.of(until) : Optional.empty();
	}

	/** Throws if the endpoint is paused. */
	void checkNotBlocked(String endpoint) {
		loadOnce();
		Instant until = blockedUntil.get(endpoint);
		Instant now = clock.instant();
		if (until != null && now.isBefore(until)) {
			throw new SpotifyRateLimitedException(endpoint, Duration.between(now, until), null);
		}
	}

	void recordCall(String endpoint) {
		increment(endpoint, "calls");
	}

	void block(String endpoint, Duration retryAfter, String reason) {
		Instant until = clock.instant().plus(retryAfter);
		blockedUntil.put(endpoint, until);
		increment(endpoint, "rate_limited");
		log.warn("Spotify rate limit on {}: pausing it for {}s ({})", endpoint, retryAfter.toSeconds(), reason);
		try {
			jdbc.sql("""
					INSERT INTO spotify_rate_limits (endpoint, blocked_until, reason) VALUES (:endpoint, :until, :reason)
					ON CONFLICT (endpoint) DO UPDATE SET blocked_until = EXCLUDED.blocked_until, reason = EXCLUDED.reason
					""")
				.param("endpoint", endpoint)
				.param("until", Timestamp.from(until))
				.param("reason", reason == null || reason.length() <= MAX_REASON_LENGTH ? reason
						: reason.substring(0, MAX_REASON_LENGTH))
				.update();
		}
		catch (RuntimeException e) {
			log.warn("Could not persist Spotify rate limit for {}", endpoint, e);
		}
	}

	private void increment(String endpoint, String column) {
		try {
			jdbc.sql("INSERT INTO spotify_call_counts (day, endpoint, " + column + ") VALUES (:day, :endpoint, 1) "
					+ "ON CONFLICT (day, endpoint) DO UPDATE SET " + column + " = spotify_call_counts." + column + " + 1")
				.param("day", LocalDate.now(clock.withZone(ZoneOffset.UTC)))
				.param("endpoint", endpoint)
				.update();
		}
		catch (RuntimeException e) {
			log.warn("Could not count Spotify call to {}", endpoint, e);
		}
	}

	/** Forgets the cached pauses; the next check reads them from the database again. */
	void reload() {
		loaded = false;
		blockedUntil.clear();
	}

	private void loadOnce() {
		if (loaded) {
			return;
		}
		try {
			jdbc.sql("SELECT endpoint, blocked_until FROM spotify_rate_limits WHERE blocked_until > now()")
				.query((rs, row) -> Map.entry(rs.getString(1), rs.getTimestamp(2).toInstant()))
				.list()
				.forEach(entry -> blockedUntil.merge(entry.getKey(), entry.getValue(),
						(a, b) -> a.isAfter(b) ? a : b));
			loaded = true;
		}
		catch (RuntimeException e) {
			log.warn("Could not load Spotify rate limits", e);
		}
	}

}
