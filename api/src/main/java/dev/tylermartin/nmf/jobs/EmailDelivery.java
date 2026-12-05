package dev.tylermartin.nmf.jobs;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Written with native SQL in {@link EmailDeliveryRepository}; mapped for reading. */
@Entity
@Table(name = "email_deliveries")
public class EmailDelivery {

	public enum Status {

		SENT, FAILED

	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "job_run_id", nullable = false)
	private Long jobRunId;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Status status;

	@Column(name = "release_count", nullable = false)
	private int releaseCount;

	@Column(name = "attempted_at", nullable = false)
	private Instant attemptedAt;

	private String error;

	protected EmailDelivery() {
	}

	public Long getId() {
		return id;
	}

	public Long getJobRunId() {
		return jobRunId;
	}

	public Long getUserId() {
		return userId;
	}

	public Status getStatus() {
		return status;
	}

	public int getReleaseCount() {
		return releaseCount;
	}

	public Instant getAttemptedAt() {
		return attemptedAt;
	}

	public String getError() {
		return error;
	}

}
