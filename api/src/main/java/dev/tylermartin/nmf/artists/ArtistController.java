package dev.tylermartin.nmf.artists;

import dev.tylermartin.nmf.security.Roles;
import dev.tylermartin.nmf.users.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/artists")
public class ArtistController {

	private final ArtistService artistService;
	private final UserService userService;

	public ArtistController(ArtistService artistService, UserService userService) {
		this.artistService = artistService;
		this.userService = userService;
	}

	@GetMapping("/search")
	@Operation(summary = "Search Spotify artists",
			description = "Results are cached for 24 hours. Searches that reach Spotify are limited per user "
					+ "(default 30 a minute; admins unlimited); 429 when none remain.")
	public List<ArtistResponse> search(@AuthenticationPrincipal Jwt jwt, Authentication authentication,
			@RequestParam @NotBlank @Size(max = 100) String q) {
		return artistService.search(q.strip(), userService.current(jwt).getId(), Roles.isAdmin(authentication));
	}

}
