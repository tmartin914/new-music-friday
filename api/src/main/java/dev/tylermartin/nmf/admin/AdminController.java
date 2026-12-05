package dev.tylermartin.nmf.admin;

import dev.tylermartin.nmf.limits.UsageLimits;
import dev.tylermartin.nmf.spotify.SpotifyQuota;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
@Validated
public class AdminController {

	private static final int JOB_RUNS_SHOWN = 20;
	private static final int QUOTA_DAYS_SHOWN = 7;

	private final AdminQueries queries;
	private final UsageLimits limits;
	private final SpotifyQuota spotifyQuota;
	private final UserService userService;

	public AdminController(AdminQueries queries, UsageLimits limits, SpotifyQuota spotifyQuota,
			UserService userService) {
		this.queries = queries;
		this.limits = limits;
		this.spotifyQuota = spotifyQuota;
		this.userService = userService;
	}

	/**
	 * @param limitOverrides by user id, then limit key; a null value means unlimited. Admins are always unlimited.
	 */
	public record UsersResponse(List<UsageLimits.LimitInfo> limits, List<AdminQueries.UserRow> users,
			Map<Long, Map<String, Integer>> limitOverrides) {
	}

	/** @param max uses per window; null means unlimited */
	public record LimitOverrideRequest(@Min(0) @Max(10_000) Integer max) {
	}

	public record SpotifyQuotaResponse(List<SpotifyQuota.Pause> pauses, List<SpotifyQuota.DailyCalls> calls) {
	}

	@GetMapping("/users")
	@Operation(summary = "Every user with their artists, Spotify status and limit overrides")
	public UsersResponse users() {
		return new UsersResponse(UsageLimits.definitions(), queries.users(), limits.overrides());
	}

	@PutMapping("/users/{userId}/limits/{key}")
	@Operation(summary = "Override one of a user's limits",
			description = "{\"max\": 5} allows 5 per window, {\"max\": 0} turns the action off, {\"max\": null} is unlimited.")
	public ResponseEntity<Void> setLimit(@AuthenticationPrincipal Jwt jwt, @PathVariable Long userId,
			@PathVariable String key, @RequestBody @Valid LimitOverrideRequest request) {
		limits.setOverride(userId, key, request.max() == null, request.max(), userService.current(jwt).getId());
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/users/{userId}/limits/{key}")
	@Operation(summary = "Remove an override so the user gets the default limit")
	public ResponseEntity<Void> removeLimit(@AuthenticationPrincipal Jwt jwt, @PathVariable Long userId,
			@PathVariable String key) {
		limits.setOverride(userId, key, false, null, userService.current(jwt).getId());
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/audit")
	@Operation(summary = "Audit log, newest first", description = "Page with ?before=<id of the last entry shown>.")
	public List<AdminQueries.AuditRow> audit(@RequestParam(required = false) Long before,
			@RequestParam(defaultValue = "50") @Min(1) @Max(200) int limit) {
		return queries.audit(before == null ? Long.MAX_VALUE : before, limit);
	}

	@GetMapping("/job-runs")
	@Operation(summary = "Recent weekly runs, newest first")
	public List<AdminQueries.JobRunRow> jobRuns() {
		return queries.jobRuns(JOB_RUNS_SHOWN);
	}

	@GetMapping("/spotify-quota")
	@Operation(summary = "Spotify endpoints paused by rate limits, and calls per endpoint over the last week")
	public SpotifyQuotaResponse spotifyQuota() {
		return new SpotifyQuotaResponse(spotifyQuota.activePauses(), spotifyQuota.recentCalls(QUOTA_DAYS_SHOWN));
	}

}
