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

	private final PlaylistRebuilds rebuilds;
	private final UserService userService;

	public PlaylistUpdateController(PlaylistRebuilds rebuilds, UserService userService) {
		this.rebuilds = rebuilds;
		this.userService = userService;
	}

	@PostMapping("/me/spotify/playlist")
	@Operation(summary = "Update my playlist now",
			description = "Rebuilds your playlist in the background. Artists not checked since Friday are fetched from "
					+ "Spotify first; everyone else comes from releases already stored. "
					+ "Limited per user (default 3 per 24 hours; admins unlimited); 409 if an update is already "
					+ "running, 429 if none remain. Poll GET /me/spotify for the result.")
	public ResponseEntity<Void> update(@AuthenticationPrincipal Jwt jwt, Authentication authentication) {
		rebuilds.rebuildNow(userService.current(jwt), Roles.isAdmin(authentication));
		return ResponseEntity.accepted().build();
	}

}
