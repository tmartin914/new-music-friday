package dev.tylermartin.nmf.subscriptions;

import dev.tylermartin.nmf.artists.SpotifyIds;
import dev.tylermartin.nmf.security.Roles;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/me/subscriptions")
public class SubscriptionController {

	private final SubscriptionService subscriptionService;
	private final UserService userService;

	public SubscriptionController(SubscriptionService subscriptionService, UserService userService) {
		this.subscriptionService = subscriptionService;
		this.userService = userService;
	}

	@GetMapping
	@Operation(summary = "Artists I'm subscribed to")
	public List<SubscriptionResponse> list(@AuthenticationPrincipal Jwt jwt) {
		return subscriptionService.list(userService.current(jwt));
	}

	@PutMapping("/{spotifyArtistId}")
	@Operation(summary = "Subscribe to an artist",
			description = "Idempotent. New follows are limited per user (default 20 per 24 hours; admins unlimited); "
					+ "429 when none remain.")
	public SubscriptionResponse subscribe(@AuthenticationPrincipal Jwt jwt, Authentication authentication,
			@PathVariable @Pattern(regexp = SpotifyIds.PATTERN) String spotifyArtistId) {
		return subscriptionService.subscribe(userService.current(jwt), spotifyArtistId, Roles.isAdmin(authentication));
	}

	@DeleteMapping("/{spotifyArtistId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Unsubscribe from an artist", description = "Idempotent.")
	public void unsubscribe(@AuthenticationPrincipal Jwt jwt,
			@PathVariable @Pattern(regexp = SpotifyIds.PATTERN) String spotifyArtistId) {
		subscriptionService.unsubscribe(userService.current(jwt), spotifyArtistId);
	}

	@PostMapping("/import")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Subscribe to many artists at once",
			description = "Admin only: it skips the follow limit and looks up every artist on Spotify. Imported artists' "
					+ "releases are checked by the follow catch-up and the weekly run, not straight away.")
	public ImportResponse importAll(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ImportRequest request) {
		return subscriptionService.importAll(userService.current(jwt), request.spotifyArtistIds());
	}

}
