package dev.tylermartin.nmf.access;

import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AccessController {

	private final AccessService access;
	private final UserService userService;

	public AccessController(AccessService access, UserService userService) {
		this.access = access;
		this.userService = userService;
	}

	public record AccessResponse(AccessService.UserAccess access) {
	}

	@PostMapping("/me/spotify/access-request")
	@Operation(summary = "Request Spotify playlist access", description = "Idempotent; emails the admin.")
	public AccessResponse request(@AuthenticationPrincipal Jwt jwt) {
		return new AccessResponse(access.request(userService.current(jwt)));
	}

	@GetMapping("/admin/spotify-access")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Open access requests and slot usage")
	public AccessService.Overview overview() {
		return access.overview();
	}

	@PostMapping("/admin/spotify-access/{requestId}/approve")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Approve a request", description = "Add the user in the Spotify dashboard first.")
	public AccessService.Overview approve(@AuthenticationPrincipal Jwt jwt, @PathVariable Long requestId) {
		access.approve(requestId, userService.current(jwt).getId());
		return access.overview();
	}

	@PostMapping("/admin/spotify-access/{requestId}/deny")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Deny a pending request")
	public AccessService.Overview deny(@AuthenticationPrincipal Jwt jwt, @PathVariable Long requestId) {
		access.deny(requestId, userService.current(jwt).getId());
		return access.overview();
	}

	@PostMapping("/admin/spotify-access/{requestId}/revoke")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Revoke approved access",
			description = "Deletes the user's Spotify tokens and stops their playlist. Remove them from the Spotify dashboard too.")
	public AccessService.Overview revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable Long requestId) {
		access.revoke(requestId, userService.current(jwt).getId());
		return access.overview();
	}

}
