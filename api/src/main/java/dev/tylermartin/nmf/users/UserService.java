package dev.tylermartin.nmf.users;

import dev.tylermartin.nmf.security.NmfSecurityProperties;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

	private final UserRepository users;
	private final NmfSecurityProperties securityProperties;

	public UserService(UserRepository users, NmfSecurityProperties securityProperties) {
		this.users = users;
		this.securityProperties = securityProperties;
	}

	/** The user for this token, provisioning them if this is their first request. */
	@Transactional
	public User current(Jwt jwt) {
		return users.findByAuth0Sub(jwt.getSubject()).orElseGet(() -> provision(jwt));
	}

	/** Returns the user for this token, creating the row on first sign-in and syncing email/name from Auth0. */
	@Transactional
	public User provision(Jwt jwt) {
		String email = jwt.getClaimAsString(securityProperties.claim("email"));
		if (email == null || email.isBlank()) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
					"Access token has no verified email; verify your email address and sign in again");
		}
		String name = jwt.getClaimAsString(securityProperties.claim("name"));
		users.upsertFromIdentity(jwt.getSubject(), email, name);
		return users.findByAuth0Sub(jwt.getSubject()).orElseThrow();
	}

}
