package dev.tylermartin.nmf.limits;

import dev.tylermartin.nmf.audit.AuditAction;
import dev.tylermartin.nmf.audit.AuditLog;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Rolling-window limits per user and action. Each limited action is a row in {@code usage_events}; a limit allows
 * {@code max} actions in any window, so a use frees up exactly one window after it happened.
 */
@Service
public class UsageLimits {

	/**
	 * @param max actions allowed per window, or null if unlimited
	 * @param nextAt when the next use frees up if none remain, otherwise null
	 */
	public record Allowance(Integer max, int used, Instant nextAt) {

		public Integer remaining() {
			return max == null ? null : Math.max(0, max - used);
		}

		boolean exhausted() {
			return max != null && used >= max;
		}

	}

	/** How a limit is defined, for the admin page. */
	public record LimitInfo(String key, String description, int defaultMax) {
	}

	private final JdbcClient jdbc;
	private final TransactionTemplate transaction;
	private final AuditLog audit;
	private final Clock clock;

	UsageLimits(JdbcClient jdbc, TransactionTemplate transaction, AuditLog audit, Clock clock) {
		this.jdbc = jdbc;
		this.transaction = transaction;
		this.audit = audit;
		this.clock = clock;
	}

	public static List<LimitInfo> definitions() {
		return List.of(Limit.values()).stream().map(l -> new LimitInfo(l.key(), l.description(), l.defaultMax())).toList();
	}

	/** @param admin admins are never limited */
	public Allowance allowance(Long userId, boolean admin, Limit limit) {
		Integer max = admin ? null : maxFor(userId, limit);
		if (max == null) {
			return new Allowance(null, 0, null);
		}
		List<Instant> uses = jdbc.sql("""
				SELECT at FROM usage_events WHERE user_id = :userId AND limit_key = :key AND at > :since ORDER BY at
				""")
			.param("userId", userId)
			.param("key", limit.key())
			.param("since", Timestamp.from(clock.instant().minus(limit.window())))
			.query((rs, row) -> rs.getTimestamp(1).toInstant())
			.list();
		Instant nextAt = max == 0 || uses.size() < max ? null : uses.get(uses.size() - max).plus(limit.window());
		return new Allowance(max, uses.size(), nextAt);
	}

	/** Throws if the user has none left; doesn't use one. */
	public void check(Long userId, boolean admin, Limit limit) {
		Allowance allowance = allowance(userId, admin, limit);
		if (allowance.exhausted()) {
			throw exceeded(limit, allowance);
		}
	}

	private void record(Long userId, Limit limit) {
		jdbc.sql("INSERT INTO usage_events (user_id, limit_key, at) VALUES (:userId, :key, :at)")
			.param("userId", userId)
			.param("key", limit.key())
			.param("at", Timestamp.from(clock.instant()))
			.update();
	}

	/**
	 * Checks and uses one in a single transaction, holding a per-user lock so simultaneous requests can't both take the
	 * last one. Admins aren't recorded.
	 */
	public void consume(Long userId, boolean admin, Limit limit) {
		consumeIf(userId, admin, limit, () -> true);
	}

	/**
	 * {@link #consume}, but runs {@code action} under the lock after the check and uses one only if it returns true
	 * (e.g. a follow that turned out to exist already is free). Keep the action to database work. Returns its result.
	 */
	public boolean consumeIf(Long userId, boolean admin, Limit limit, BooleanSupplier action) {
		if (admin) {
			return action.getAsBoolean();
		}
		return Boolean.TRUE.equals(transaction.execute(status -> {
			jdbc.sql("SELECT pg_advisory_xact_lock(:userId, :key)")
				.param("userId", userId.intValue())
				.param("key", limit.ordinal())
				.query()
				.singleRow();
			check(userId, false, limit);
			boolean used = action.getAsBoolean();
			if (used) {
				record(userId, limit);
			}
			return used;
		}));
	}

	/** Each user's overrides by limit key; a null value means unlimited. */
	public Map<Long, Map<String, Integer>> overrides() {
		Map<Long, Map<String, Integer>> overrides = new LinkedHashMap<>();
		jdbc.sql("SELECT user_id, limit_key, max_uses FROM limit_overrides ORDER BY user_id, limit_key").query(rs -> {
			overrides.computeIfAbsent(rs.getLong(1), id -> new HashMap<>()).put(rs.getString(2), (Integer) rs.getObject(3));
		});
		return overrides;
	}

	/**
	 * @param unlimited true for no limit; otherwise {@code max} applies, or the default if {@code max} is null
	 */
	public void setOverride(Long userId, String key, boolean unlimited, Integer max, Long adminId) {
		Limit limit = Optional.ofNullable(Limit.fromKey(key))
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No limit " + key));
		transaction.executeWithoutResult(status -> {
			Map<String, Object> before = overrideState(userId, limit);
			if (!unlimited && max == null) {
				jdbc.sql("DELETE FROM limit_overrides WHERE user_id = :userId AND limit_key = :key")
					.param("userId", userId)
					.param("key", key)
					.update();
			}
			else {
				int updated = jdbc.sql("""
						INSERT INTO limit_overrides (user_id, limit_key, max_uses)
						SELECT id, :key, :max FROM users WHERE id = :userId
						ON CONFLICT (user_id, limit_key) DO UPDATE SET max_uses = EXCLUDED.max_uses, updated_at = now()
						""").param("userId", userId).param("key", key).param("max", unlimited ? null : max).update();
				if (updated == 0) {
					throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No user " + userId);
				}
			}
			audit.record(adminId, AuditAction.LIMIT_OVERRIDE_CHANGED, userId, before, overrideState(userId, limit));
		});
	}

	/** Deletes usage older than the longest window; nothing reads it after that. */
	public int prune() {
		Duration longest = List.of(Limit.values()).stream().map(Limit::window).max(Duration::compareTo).orElseThrow();
		return jdbc.sql("DELETE FROM usage_events WHERE at < :before")
			.param("before", Timestamp.from(clock.instant().minus(longest)))
			.update();
	}

	private Integer maxFor(Long userId, Limit limit) {
		return override(userId, limit).orElse(Optional.of(limit.defaultMax())).orElse(null);
	}

	/** Empty: no override. Present but empty inside: unlimited. */
	private Optional<Optional<Integer>> override(Long userId, Limit limit) {
		return jdbc.sql("SELECT max_uses FROM limit_overrides WHERE user_id = :userId AND limit_key = :key")
			.param("userId", userId)
			.param("key", limit.key())
			.query((rs, row) -> Optional.ofNullable((Integer) rs.getObject(1)))
			.optional();
	}

	private Map<String, Object> overrideState(Long userId, Limit limit) {
		Optional<Optional<Integer>> override = override(userId, limit);
		Object value = override.isEmpty() ? "default" : override.get().<Object>map(max -> max).orElse("unlimited");
		return Map.of("limit", limit.key(), "max", value);
	}

	private ResponseStatusException exceeded(Limit limit, Allowance allowance) {
		if (allowance.max() == 0) {
			return new ResponseStatusException(HttpStatus.FORBIDDEN,
					capitalize(limit.noun()) + " are turned off for your account");
		}
		return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You've used all " + allowance.max() + " "
				+ limit.noun() + " allowed per " + limit.windowLabel() + ". Try again " + untilText(allowance.nextAt()) + ".");
	}

	private String untilText(Instant nextAt) {
		long minutes = Math.max(1, (Duration.between(clock.instant(), nextAt).toSeconds() + 59) / 60);
		if (minutes <= 1) {
			return "in a minute";
		}
		if (minutes < 90) {
			return "in " + minutes + " minutes";
		}
		long hours = (minutes + 59) / 60;
		return "in " + hours + " hours";
	}

	private static String capitalize(String text) {
		return Character.toUpperCase(text.charAt(0)) + text.substring(1);
	}

}
