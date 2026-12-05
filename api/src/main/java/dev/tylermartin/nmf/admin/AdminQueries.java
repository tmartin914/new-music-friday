package dev.tylermartin.nmf.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Read-only views across features for the admin pages. Changes go through the owning feature's service so they're
 * validated and audited there.
 */
@Component
class AdminQueries {

	/**
	 * @param spotifyAccess latest access request status, or null if they never asked
	 * @param playlistUpdateLimit admin override, or null for the default
	 */
	public record UserRow(Long id, String email, String name, String zip, int radiusMiles, boolean emailsEnabled,
			Instant createdAt, int artistCount, String spotifyAccess, boolean spotifyConnected, boolean needsReconnect,
			Integer playlistUpdateLimit) {
	}

	public record AuditRow(Long id, Instant at, String action, String actor, String target, String before, String after) {
	}

	public record JobRunRow(Long id, LocalDate runDate, String status, int attempts, Instant startedAt, Instant finishedAt,
			int artistsChecked, int artistFailures, int playlistsBuilt, int playlistFailures, int emailsSent,
			int emailsFailed, String error) {
	}

	private final JdbcClient jdbc;

	AdminQueries(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<UserRow> users() {
		return jdbc.sql("""
				SELECT u.id, u.email, u.name, u.zip, u.radius_miles, u.unsubscribed, u.created_at, u.playlist_update_limit,
				       (SELECT count(*) FROM subscriptions s WHERE s.user_id = u.id) AS artist_count,
				       (SELECT ar.status FROM access_requests ar WHERE ar.user_id = u.id ORDER BY ar.id DESC LIMIT 1)
				           AS spotify_access,
				       sc.user_id IS NOT NULL AS spotify_connected,
				       COALESCE(sc.needs_reconnect, FALSE) AS needs_reconnect
				FROM users u
				LEFT JOIN spotify_connections sc ON sc.user_id = u.id
				ORDER BY u.id
				""")
			.query((rs, row) -> new UserRow(rs.getLong("id"), rs.getString("email"), rs.getString("name"),
					rs.getString("zip"), rs.getInt("radius_miles"), !rs.getBoolean("unsubscribed"),
					instant(rs, "created_at"), rs.getInt("artist_count"), rs.getString("spotify_access"),
					rs.getBoolean("spotify_connected"), rs.getBoolean("needs_reconnect"),
					(Integer) rs.getObject("playlist_update_limit")))
			.list();
	}

	/** Newest first, {@code limit} entries older than {@code beforeId}. */
	List<AuditRow> audit(long beforeId, int limit) {
		return jdbc.sql("""
				SELECT a.id, a.at, a.action, actor.email AS actor, target.email AS target,
				       a.before_state::text AS before_state, a.after_state::text AS after_state
				FROM audit_log a
				LEFT JOIN users actor ON actor.id = a.actor_user_id
				LEFT JOIN users target ON target.id = a.target_user_id
				WHERE a.id < :beforeId
				ORDER BY a.id DESC
				LIMIT :limit
				""")
			.param("beforeId", beforeId)
			.param("limit", limit)
			.query((rs, row) -> new AuditRow(rs.getLong("id"), instant(rs, "at"), rs.getString("action"),
					rs.getString("actor"), rs.getString("target"), rs.getString("before_state"),
					rs.getString("after_state")))
			.list();
	}

	List<JobRunRow> jobRuns(int limit) {
		return jdbc.sql("SELECT * FROM job_runs ORDER BY run_date DESC LIMIT :limit")
			.param("limit", limit)
			.query((rs, row) -> new JobRunRow(rs.getLong("id"), rs.getDate("run_date").toLocalDate(),
					rs.getString("status"), rs.getInt("attempts"), instant(rs, "started_at"), instant(rs, "finished_at"),
					rs.getInt("artists_checked"), rs.getInt("artist_failures"), rs.getInt("playlists_built"),
					rs.getInt("playlist_failures"), rs.getInt("emails_sent"), rs.getInt("emails_failed"),
					rs.getString("error")))
			.list();
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp timestamp = rs.getTimestamp(column);
		return timestamp == null ? null : timestamp.toInstant();
	}

}
