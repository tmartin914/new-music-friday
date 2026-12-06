package dev.tylermartin.nmf.jobs;

import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class JobController {

	private final WeeklyJob weeklyJob;
	private final JobRunRepository jobRuns;
	private final UserService userService;
	private final FollowCatchUp followCatchUp;

	public JobController(WeeklyJob weeklyJob, JobRunRepository jobRuns, UserService userService,
			FollowCatchUp followCatchUp) {
		this.weeklyJob = weeklyJob;
		this.jobRuns = jobRuns;
		this.userService = userService;
		this.followCatchUp = followCatchUp;
	}

	/** @param status the existing run's status when this call didn't start one */
	public record JobStartResponse(LocalDate runDate, boolean started, Long runId, JobRun.Status status) {
	}

	public record TestEmailResponse(String sentTo, String subject, int releaseCount) {
	}

	@PostMapping("/internal/jobs/weekly")
	@SecurityRequirements
	@Operation(summary = "Start this week's run (scheduler only)",
			description = "Authenticated with the X-Job-Secret header. Returns 202 when a run starts, 200 when today's "
					+ "run already succeeded or is in progress.")
	public ResponseEntity<JobStartResponse> startWeekly() {
		return weeklyJob.start()
			.map(runId -> ResponseEntity.status(HttpStatus.ACCEPTED)
				.body(new JobStartResponse(weeklyJob.today(), true, runId, JobRun.Status.RUNNING)))
			.orElseGet(() -> {
				JobRun existing = jobRuns.findByRunDate(weeklyJob.today()).orElseThrow();
				return ResponseEntity
					.ok(new JobStartResponse(existing.getRunDate(), false, existing.getId(), existing.getStatus()));
			});
	}

	@PostMapping("/internal/jobs/catch-up")
	@SecurityRequirements
	@Operation(summary = "Check releases for follows that couldn't be checked (scheduler only)",
			description = "Authenticated with the X-Job-Secret header. Checks a few artists followed while Spotify had "
					+ "paused album lookups; does nothing while the pause lasts or on Thursdays and Fridays.")
	public FollowCatchUp.Result catchUp() {
		return followCatchUp.run();
	}

	@PostMapping("/admin/jobs/weekly/test-email")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Email this week's digest to me only", description = "Admin only. Doesn't affect run history.")
	public TestEmailResponse sendTestEmail(@AuthenticationPrincipal Jwt jwt) {
		var user = userService.current(jwt);
		var email = weeklyJob.sendTest(user);
		return new TestEmailResponse(user.getEmail(), email.subject(), email.releaseCount());
	}

}
