package dev.tylermartin.nmf.flags;

import dev.tylermartin.nmf.audit.AuditAction;
import dev.tylermartin.nmf.audit.AuditLog;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Global on/off per flag, with per-user overrides that win over the global setting. */
@Service
public class FlagService {

	/** @param overrides user id to enabled */
	public record FlagState(String key, String description, boolean enabled, Map<Long, Boolean> overrides) {
	}

	private final JdbcClient jdbc;
	private final AuditLog audit;

	public FlagService(JdbcClient jdbc, AuditLog audit) {
		this.jdbc = jdbc;
		this.audit = audit;
	}

	public boolean isEnabled(Flag flag, Long userId) {
		return jdbc.sql("""
				SELECT COALESCE(o.enabled, f.enabled) FROM feature_flags f
				LEFT JOIN flag_overrides o ON o.flag_key = f.key AND o.user_id = :userId
				WHERE f.key = :key
				""").param("key", flag.key()).param("userId", userId).query(Boolean.class).optional().orElse(false);
	}

	/** Whether the flag is on for anyone, globally or through an override. */
	public boolean anyEnabled(Flag flag) {
		return jdbc.sql("""
				SELECT f.enabled OR EXISTS (SELECT 1 FROM flag_overrides o WHERE o.flag_key = f.key AND o.enabled)
				FROM feature_flags f WHERE f.key = :key
				""").param("key", flag.key()).query(Boolean.class).optional().orElse(false);
	}

	/** Every flag's effective value for the user, keyed by flag key. */
	public Map<String, Boolean> enabledFor(Long userId) {
		Map<String, Boolean> flags = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT f.key, COALESCE(o.enabled, f.enabled) AS enabled FROM feature_flags f
				LEFT JOIN flag_overrides o ON o.flag_key = f.key AND o.user_id = :userId
				ORDER BY f.key
				""").param("userId", userId).query(rs -> {
			flags.put(rs.getString(1), rs.getBoolean(2));
		});
		return flags;
	}

	public List<FlagState> list() {
		Map<String, Map<Long, Boolean>> overrides = new HashMap<>();
		jdbc.sql("SELECT flag_key, user_id, enabled FROM flag_overrides")
			.query((rs, row) -> overrides.computeIfAbsent(rs.getString(1), key -> new LinkedHashMap<>())
				.put(rs.getLong(2), rs.getBoolean(3)))
			.list();
		return jdbc.sql("SELECT key, description, enabled FROM feature_flags ORDER BY key")
			.query((rs, row) -> new FlagState(rs.getString(1), rs.getString(2), rs.getBoolean(3),
					overrides.getOrDefault(rs.getString(1), Map.of())))
			.list();
	}

	@Transactional
	public void setGlobal(String key, boolean enabled, Long adminId) {
		boolean before = currentGlobal(key);
		jdbc.sql("UPDATE feature_flags SET enabled = :enabled, updated_at = now() WHERE key = :key")
			.param("enabled", enabled)
			.param("key", key)
			.update();
		audit.record(adminId, AuditAction.FLAG_CHANGED, null, Map.of("flag", key, "enabled", before),
				Map.of("flag", key, "enabled", enabled));
	}

	/** @param enabled null removes the override, so the user gets the global setting */
	@Transactional
	public void setOverride(String key, Long userId, Boolean enabled, Long adminId) {
		currentGlobal(key);
		Boolean before = jdbc.sql("SELECT enabled FROM flag_overrides WHERE flag_key = :key AND user_id = :userId")
			.param("key", key)
			.param("userId", userId)
			.query(Boolean.class)
			.optional()
			.orElse(null);
		if (enabled == null) {
			jdbc.sql("DELETE FROM flag_overrides WHERE flag_key = :key AND user_id = :userId")
				.param("key", key)
				.param("userId", userId)
				.update();
		}
		else {
			int updated = jdbc.sql("""
					INSERT INTO flag_overrides (flag_key, user_id, enabled)
					SELECT :key, id, :enabled FROM users WHERE id = :userId
					ON CONFLICT (flag_key, user_id) DO UPDATE SET enabled = EXCLUDED.enabled, updated_at = now()
					""").param("key", key).param("userId", userId).param("enabled", enabled).update();
			if (updated == 0) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No user " + userId);
			}
		}
		audit.record(adminId, AuditAction.FLAG_OVERRIDE_CHANGED, userId, overrideState(key, before),
				overrideState(key, enabled));
	}

	private boolean currentGlobal(String key) {
		return jdbc.sql("SELECT enabled FROM feature_flags WHERE key = :key")
			.param("key", key)
			.query(Boolean.class)
			.optional()
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No flag " + key));
	}

	private static Map<String, Object> overrideState(String key, Boolean enabled) {
		return enabled == null ? Map.of("flag", key, "override", "none") : Map.of("flag", key, "override", enabled);
	}

}
