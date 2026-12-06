package dev.tylermartin.nmf.concerts;

import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.limits.Limit;
import dev.tylermartin.nmf.limits.UsageLimits;
import dev.tylermartin.nmf.security.Roles;
import dev.tylermartin.nmf.users.User;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ConcertController {

	/**
	 * @param checkedAt when the user's artists were last checked on Ticketmaster, or null if never
	 * @param nextCheckAt when the user can check again if they've used their checks, otherwise null
	 */
	public record MyConcerts(List<ConcertService.Concert> concerts, Instant checkedAt, Instant nextCheckAt) {
	}

	/** @param newNearby nearby shows that weren't listed before this check */
	public record CheckResult(int artistsChecked, int newNearby, MyConcerts result) {
	}

	private final ConcertService concerts;
	private final ArtistRepository artists;
	private final UserService userService;
	private final UsageLimits limits;

	public ConcertController(ConcertService concerts, ArtistRepository artists, UserService userService,
			UsageLimits limits) {
		this.concerts = concerts;
		this.artists = artists;
		this.userService = userService;
		this.limits = limits;
	}

	@GetMapping("/me/concerts")
	@Operation(summary = "Upcoming shows by followed artists within the user's radius",
			description = "Requires the concerts flag. Empty until the user sets a zip code.")
	public MyConcerts mine(@AuthenticationPrincipal Jwt jwt, Authentication authentication) {
		User user = enabledUser(jwt);
		return myConcerts(user, Roles.isAdmin(authentication));
	}

	@PostMapping("/me/concerts/check")
	@Operation(summary = "Fetch the user's artists' upcoming shows from Ticketmaster now",
			description = "Limited per user (concert-check). Takes about a quarter second per artist.")
	public CheckResult check(@AuthenticationPrincipal Jwt jwt, Authentication authentication) {
		User user = enabledUser(jwt);
		boolean admin = Roles.isAdmin(authentication);
		requireConfigured();
		limits.consume(user.getId(), admin, Limit.CONCERT_CHECK);
		Set<String> before = eventIds(concerts.upcomingFor(user, false));
		var followed = artists.findAllForUser(user.getId());
		concerts.refresh(followed);
		MyConcerts after = myConcerts(user, admin);
		int newNearby = (int) after.concerts().stream().filter(c -> !before.contains(c.eventId())).count();
		return new CheckResult(followed.size(), newNearby, after);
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
		requireConfigured();
		return concerts.refresh(artists.findAllWithSubscribers());
	}

	private User enabledUser(Jwt jwt) {
		User user = userService.current(jwt);
		if (!concerts.isEnabledFor(user)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Concerts aren't available");
		}
		return user;
	}

	private void requireConfigured() {
		if (!concerts.isConfigured()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Ticketmaster isn't configured");
		}
	}

	private MyConcerts myConcerts(User user, boolean admin) {
		return new MyConcerts(concerts.upcomingFor(user, false), concerts.lastCheckedFor(user.getId()),
				limits.allowance(user.getId(), admin, Limit.CONCERT_CHECK).nextAt());
	}

	private static Set<String> eventIds(List<ConcertService.Concert> shows) {
		return shows.stream().map(ConcertService.Concert::eventId).collect(Collectors.toSet());
	}

}
