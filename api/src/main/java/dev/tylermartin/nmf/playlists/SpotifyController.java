package dev.tylermartin.nmf.playlists;

import dev.tylermartin.nmf.access.AccessService;
import dev.tylermartin.nmf.security.Roles;
import dev.tylermartin.nmf.users.User;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SpotifyController {

	private final SpotifyConnectService connect;
	private final SpotifyConnectionRepository connections;
	private final AccessService access;
	private final UserService userService;
	private final PlaylistService playlists;
	private final Clock clock;

	SpotifyController(SpotifyConnectService connect, SpotifyConnectionRepository connections, AccessService access,
			UserService userService, PlaylistService playlists, Clock clock) {
		this.connect = connect;
		this.connections = connections;
		this.access = access;
		this.userService = userService;
		this.playlists = playlists;
		this.clock = clock;
	}

	/**
	 * @param updating whether a playlist build is running
	 * @param updateLimit how many updates the user may request per rolling 24 hours; null if unlimited
	 * @param updatesRemaining how many of those are available now; null if unlimited
	 * @param nextUpdateAt when the next update frees up if none remain, otherwise null
	 * @param lastError why the last playlist build failed, if it did
	 */
	public record SpotifyStatus(AccessService.UserAccess access, boolean connected, boolean needsReconnect,
			String displayName, String playlistUrl, Integer playlistTrackCount, Instant playlistBuiltAt,
			boolean updating, Integer updateLimit, Integer updatesRemaining, Instant nextUpdateAt, String lastError) {
	}

	public record ConnectResponse(String url) {
	}

	@GetMapping("/me/spotify")
	@Operation(summary = "Spotify access and connection status")
	public SpotifyStatus status(@AuthenticationPrincipal Jwt jwt, Authentication authentication) {
		User user = userService.current(jwt);
		var accessStatus = access.accessFor(user.getId());
		Instant now = clock.instant();
		return connections.findById(user.getId()).map(c -> {
			var allowance = playlists.manualUpdateAllowance(user.getId(), Roles.isAdmin(authentication));
			return new SpotifyStatus(accessStatus, true, c.isNeedsReconnect(), c.getDisplayName(), c.getPlaylistUrl(),
					c.getPlaylistTrackCount(), c.getPlaylistBuiltAt(), PlaylistService.isBuilding(c, now),
					allowance.max(), allowance.remaining(), allowance.nextAt(), c.getLastError());
		}).orElseGet(() -> new SpotifyStatus(accessStatus, false, false, null, null, null, null, false, 0, 0, null, null));
	}

	@PostMapping("/me/spotify/connect")
	@Operation(summary = "Start connecting Spotify",
			description = "Returns the Spotify sign-in URL. Requires approved access. The link works once, for 10 minutes.")
	public ConnectResponse connect(@AuthenticationPrincipal Jwt jwt) {
		return new ConnectResponse(connect.connectUrl(userService.current(jwt)));
	}

	@DeleteMapping("/me/spotify")
	@Operation(summary = "Disconnect Spotify", description = "Deletes the stored Spotify tokens. The playlist stays in Spotify.")
	public ResponseEntity<Void> disconnect(@AuthenticationPrincipal Jwt jwt) {
		connect.disconnect(userService.current(jwt));
		return ResponseEntity.noContent().build();
	}

	@Hidden
	@GetMapping("/spotify/callback")
	public ResponseEntity<Void> callback(@RequestParam(required = false) String code,
			@RequestParam(required = false) String state, @RequestParam(required = false) String error) {
		return ResponseEntity.status(302).location(URI.create(connect.handleCallback(code, state, error))).build();
	}

}
