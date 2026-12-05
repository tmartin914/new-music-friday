package dev.tylermartin.nmf.jobs;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface EmailDeliveryRepository extends JpaRepository<EmailDelivery, Long> {

	boolean existsByJobRunIdAndUserIdAndStatus(Long jobRunId, Long userId, EmailDelivery.Status status);

	/** A retried run overwrites the user's earlier failed attempt. */
	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			INSERT INTO email_deliveries (job_run_id, user_id, status, release_count, error)
			VALUES (:jobRunId, :userId, :status, :releaseCount, :error)
			ON CONFLICT (job_run_id, user_id) DO UPDATE
			    SET status = EXCLUDED.status, release_count = EXCLUDED.release_count,
			        error = EXCLUDED.error, attempted_at = now()
			""")
	void record(Long jobRunId, Long userId, String status, int releaseCount, String error);

}
