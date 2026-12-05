package dev.tylermartin.nmf.flags;

import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
public class FlagController {

	private final FlagService flags;
	private final UserService userService;

	public FlagController(FlagService flags, UserService userService) {
		this.flags = flags;
		this.userService = userService;
	}

	public record EnabledRequest(@NotNull Boolean enabled) {
	}

	@GetMapping("/me/flags")
	@Operation(summary = "Feature flags for the current user")
	public Map<String, Boolean> mine(@AuthenticationPrincipal Jwt jwt) {
		return flags.enabledFor(userService.current(jwt).getId());
	}

	@GetMapping("/admin/flags")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "All flags with their per-user overrides")
	public List<FlagService.FlagState> list() {
		return flags.list();
	}

	@PutMapping("/admin/flags/{key}")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Turn a flag on or off for everyone without an override")
	public ResponseEntity<Void> setGlobal(@AuthenticationPrincipal Jwt jwt, @PathVariable String key,
			@RequestBody @Validated EnabledRequest request) {
		flags.setGlobal(key, request.enabled(), userService.current(jwt).getId());
		return ResponseEntity.noContent().build();
	}

	@PutMapping("/admin/flags/{key}/overrides/{userId}")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Override a flag for one user")
	public ResponseEntity<Void> setOverride(@AuthenticationPrincipal Jwt jwt, @PathVariable String key,
			@PathVariable Long userId, @RequestBody @Validated EnabledRequest request) {
		flags.setOverride(key, userId, request.enabled(), userService.current(jwt).getId());
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/admin/flags/{key}/overrides/{userId}")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Remove a user's override so they get the global setting")
	public ResponseEntity<Void> removeOverride(@AuthenticationPrincipal Jwt jwt, @PathVariable String key,
			@PathVariable Long userId) {
		flags.setOverride(key, userId, null, userService.current(jwt).getId());
		return ResponseEntity.noContent().build();
	}

}
