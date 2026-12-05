package dev.tylermartin.nmf.admin;

import dev.tylermartin.nmf.playlists.PlaylistService;
import dev.tylermartin.nmf.spotify.SpotifyQuota;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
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
	private final PlaylistService playlists;
	private final SpotifyQuota spotifyQuota;
	private final UserService userService;

	public AdminController(AdminQueries queries, PlaylistService playlists, SpotifyQuota spotifyQuota,
			UserService userService) {
		this.queries = queries;
		this.playlists = playlists;
		this.spotifyQuota = spotifyQuota;
		this.userService = userService;
	}

	public record UsersResponse(int defaultPlaylistUpdateLimit, List<AdminQueries.UserRow> users) {
	}

	/** @param limit null to go back to the default */
	public record PlaylistLimitRequest(@Min(0) @Max(50) Integer limit) {
	}

	public record SpotifyQuotaResponse(List<SpotifyQuota.Pause> pauses, List<SpotifyQuota.DailyCalls> calls) {
	}

	@GetMapping("/users")
	@Operation(summary = "Every user with their artists, Spotify status and limit overrides")
	public UsersResponse users() {
		return new UsersResponse(PlaylistService.defaultUpdateLimit(), queries.users());
	}

	@PutMapping("/users/{userId}/playlist-limit")
	@Operation(summary = "Override how many playlist updates a user may request per 24 hours",
			description = "Send {\"limit\": null} to go back to the default. 0 turns their updates off.")
	public ResponseEntity<Void> setPlaylistLimit(@AuthenticationPrincipal Jwt jwt, @PathVariable Long userId,
			@RequestBody @Valid PlaylistLimitRequest request) {
		playlists.setUpdateLimit(userId, request.limit(), userService.current(jwt).getId());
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
