package dev.tylermartin.nmf.security;

import org.springframework.security.core.Authentication;

public final class Roles {

	private Roles() {
	}

	public static boolean isAdmin(Authentication authentication) {
		return authentication != null && authentication.getAuthorities()
			.stream()
			.anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
	}

}
