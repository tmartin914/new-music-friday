package dev.tylermartin.nmf.users;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/me")
public class MeController {

	private final UserService userService;

	public MeController(UserService userService) {
		this.userService = userService;
	}

	@GetMapping
	@Operation(summary = "Current user", description = "Creates the user on first sign-in.")
	public MeResponse me(JwtAuthenticationToken authentication) {
		User user = userService.provision(authentication.getToken());
		return MeResponse.from(user, roles(authentication));
	}

	@PutMapping("/settings")
	@Operation(summary = "Update zip code, concert radius and weekly email preference")
	public MeResponse updateSettings(JwtAuthenticationToken authentication,
			@RequestBody @Valid SettingsRequest request) {
		User user = userService.updateSettings(authentication.getToken(), request);
		return MeResponse.from(user, roles(authentication));
	}

	private static Set<String> roles(JwtAuthenticationToken authentication) {
		Set<String> roles = new TreeSet<>();
		for (GrantedAuthority authority : authentication.getAuthorities()) {
			String name = authority.getAuthority();
			if (name != null && name.startsWith("ROLE_")) {
				roles.add(name.substring("ROLE_".length()));
			}
		}
		return roles;
	}

}
