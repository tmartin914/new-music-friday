package dev.tylermartin.nmf.concerts;

import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.users.User;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ConcertController {

	private final ConcertService concerts;
	private final ArtistRepository artists;
	private final UserService userService;

	public ConcertController(ConcertService concerts, ArtistRepository artists, UserService userService) {
		this.concerts = concerts;
		this.artists = artists;
		this.userService = userService;
	}

	@GetMapping("/me/concerts")
	@Operation(summary = "Upcoming shows by followed artists within the user's radius",
			description = "Requires the concerts flag. Empty until the user sets a zip code.")
	public List<ConcertService.Concert> mine(@AuthenticationPrincipal Jwt jwt) {
		User user = userService.current(jwt);
		if (!concerts.isEnabledFor(user)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Concerts aren't available");
		}
		return concerts.upcomingFor(user, false);
	}

	@PostMapping("/admin/concerts/refresh")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Fetch every followed artist's upcoming shows from Ticketmaster now",
			description = "Normally part of the weekly run. Takes about a second per artist.")
	public ConcertService.RefreshResult refresh() {
		return refreshAll();
	}

	@PostMapping("/internal/concerts/refresh")
	@SecurityRequirements
	@Operation(summary = "Fetch every followed artist's upcoming shows (scheduler only)",
			description = "Authenticated with the X-Job-Secret header. For refreshing shows between weekly runs; sends no email.")
	public ConcertService.RefreshResult refreshFromScheduler() {
		return refreshAll();
	}

	private ConcertService.RefreshResult refreshAll() {
		if (!concerts.isConfigured()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Ticketmaster isn't configured");
		}
		return concerts.refresh(artists.findAllWithSubscribers());
	}

}
