package dev.tylermartin.nmf.access;

import dev.tylermartin.nmf.users.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Entity
@Table(name = "access_requests")
public class AccessRequest {

	public enum Status {

		PENDING, APPROVED, DENIED, REVOKED

	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false, updatable = false)
	private User user;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Status status;

	@Column(name = "requested_at", nullable = false, insertable = false, updatable = false)
	private Instant requestedAt;

	@Column(name = "decided_by")
	private Long decidedBy;

	@Column(name = "decided_at")
	private Instant decidedAt;

	protected AccessRequest() {
	}

	AccessRequest(User user) {
		this.user = user;
		this.status = Status.PENDING;
	}

	void decide(Status from, Status to, Long adminId) {
		if (status != from) {
			throw new ResponseStatusException(HttpStatus.CONFLICT,
					"Request is " + status.name().toLowerCase() + ", not " + from.name().toLowerCase());
		}
		this.status = to;
		this.decidedBy = adminId;
		this.decidedAt = Instant.now();
	}

	Map<String, Object> snapshot() {
		return Map.of("requestId", id, "status", status.name());
	}

	public Long getId() {
		return id;
	}

	public User getUser() {
		return user;
	}

	public Status getStatus() {
		return status;
	}

	public Instant getRequestedAt() {
		return requestedAt;
	}

	public Long getDecidedBy() {
		return decidedBy;
	}

	public Instant getDecidedAt() {
		return decidedAt;
	}

}
