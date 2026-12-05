package dev.tylermartin.nmf.jobs;

import dev.tylermartin.nmf.security.Roles;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlaylistUpdateController {

	private final WeeklyJob weeklyJob;
	private final UserService userService;

	public PlaylistUpdateController(WeeklyJob weeklyJob, UserService userService) {
		this.weeklyJob = weeklyJob;
		this.userService = userService;
	}

	@PostMapping("/me/spotify/playlist")
	@Operation(summary = "Update my playlist now",
			description = "Rebuilds your playlist in the background from releases already found by the weekly run. "
					+ "Limited per user (default 3 per 24 hours; admins unlimited); 409 if an update is already "
					+ "running, 429 if none remain. Poll GET /me/spotify for the result.")
	public ResponseEntity<Void> update(@AuthenticationPrincipal Jwt jwt, Authentication authentication) {
		weeklyJob.updatePlaylistNow(userService.current(jwt), Roles.isAdmin(authentication));
		return ResponseEntity.accepted().build();
	}

}
