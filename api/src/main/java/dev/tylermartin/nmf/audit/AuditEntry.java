package dev.tylermartin.nmf.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "audit_log")
public class AuditEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "actor_user_id")
	private Long actorUserId;

	@Column(nullable = false)
	private String action;

	@Column(name = "target_user_id")
	private Long targetUserId;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "before_state")
	private Map<String, Object> before;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "after_state")
	private Map<String, Object> after;

	@Column(nullable = false, insertable = false, updatable = false)
	private Instant at;

	protected AuditEntry() {
	}

	AuditEntry(Long actorUserId, AuditAction action, Long targetUserId, Map<String, Object> before,
			Map<String, Object> after) {
		this.actorUserId = actorUserId;
		this.action = action.name();
		this.targetUserId = targetUserId;
		this.before = before;
		this.after = after;
	}

	public Long getId() {
		return id;
	}

	public Long getActorUserId() {
		return actorUserId;
	}

	public String getAction() {
		return action;
	}

	public Long getTargetUserId() {
		return targetUserId;
	}

	public Map<String, Object> getBefore() {
		return before;
	}

	public Map<String, Object> getAfter() {
		return after;
	}

	public Instant getAt() {
		return at;
	}

}
