package dev.tylermartin.nmf.jobs;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface JobRunRepository extends JpaRepository<JobRun, Long> {

	Optional<JobRun> findByRunDate(LocalDate runDate);

	/**
	 * Atomically claims the run for a date: creates it, or restarts it if the last attempt failed or has been stuck
	 * for an hour (e.g. the server restarted mid-run). Returns nothing if it already succeeded or is running.
	 */
	@Transactional
	@Query(nativeQuery = true, value = """
			INSERT INTO job_runs (run_date, status) VALUES (:runDate, 'RUNNING')
			ON CONFLICT (run_date) DO UPDATE
			    SET status = 'RUNNING', attempts = job_runs.attempts + 1, started_at = now(),
			        finished_at = NULL, error = NULL
			    WHERE job_runs.status = 'FAILED'
			       OR (job_runs.status = 'RUNNING' AND job_runs.started_at < now() - INTERVAL '1 hour')
			RETURNING id
			""")
	Optional<Long> claim(LocalDate runDate);

	@Transactional
	@Modifying
	@Query(nativeQuery = true, value = """
			UPDATE job_runs SET
			    status = :status,
			    finished_at = now(),
			    artists_checked = :artistsChecked,
			    artist_failures = :artistFailures,
			    playlists_built = :playlistsBuilt,
			    playlist_failures = :playlistFailures,
			    emails_sent = (SELECT count(*) FROM email_deliveries d WHERE d.job_run_id = :id AND d.status = 'SENT'),
			    emails_failed = (SELECT count(*) FROM email_deliveries d WHERE d.job_run_id = :id AND d.status = 'FAILED'),
			    error = :error
			WHERE id = :id
			""")
	void finish(Long id, String status, int artistsChecked, int artistFailures, int playlistsBuilt,
			int playlistFailures, String error);

}
