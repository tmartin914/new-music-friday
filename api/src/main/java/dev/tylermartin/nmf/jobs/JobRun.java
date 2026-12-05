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
import java.time.LocalDate;

/** Written with native SQL in {@link JobRunRepository}; mapped for reading. */
@Entity
@Table(name = "job_runs")
public class JobRun {

	public enum Status {

		RUNNING, SUCCEEDED, FAILED

	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "run_date", nullable = false, unique = true)
	private LocalDate runDate;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Status status;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "started_at", nullable = false)
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	@Column(name = "artists_checked", nullable = false)
	private int artistsChecked;

	@Column(name = "artist_failures", nullable = false)
	private int artistFailures;

	@Column(name = "playlists_built", nullable = false)
	private int playlistsBuilt;

	@Column(name = "playlist_failures", nullable = false)
	private int playlistFailures;

	@Column(name = "emails_sent", nullable = false)
	private int emailsSent;

	@Column(name = "emails_failed", nullable = false)
	private int emailsFailed;

	private String error;

	protected JobRun() {
	}

	public Long getId() {
		return id;
	}

	public LocalDate getRunDate() {
		return runDate;
	}

	public Status getStatus() {
		return status;
	}

	public int getAttempts() {
		return attempts;
	}

	public Instant getStartedAt() {
		return startedAt;
	}

	public Instant getFinishedAt() {
		return finishedAt;
	}

	public int getArtistsChecked() {
		return artistsChecked;
	}

	public int getArtistFailures() {
		return artistFailures;
	}

	public int getPlaylistsBuilt() {
		return playlistsBuilt;
	}

	public int getPlaylistFailures() {
		return playlistFailures;
	}

	public int getEmailsSent() {
		return emailsSent;
	}

	public int getEmailsFailed() {
		return emailsFailed;
	}

	public String getError() {
		return error;
	}

}
