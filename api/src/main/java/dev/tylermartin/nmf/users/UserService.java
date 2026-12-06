package dev.tylermartin.nmf.users;

import dev.tylermartin.nmf.geo.ZipCodes;
import dev.tylermartin.nmf.security.NmfSecurityProperties;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

	private static final Logger log = LoggerFactory.getLogger(UserService.class);

	private final UserRepository users;
	private final NmfSecurityProperties securityProperties;
	private final ZipCodes zipCodes;

	public UserService(UserRepository users, NmfSecurityProperties securityProperties, ZipCodes zipCodes) {
		this.users = users;
		this.securityProperties = securityProperties;
		this.zipCodes = zipCodes;
	}

	public Optional<User> findByUnsubscribeToken(UUID token) {
		return users.findByUnsubscribeToken(token);
	}

	/** Returns false if no user has this token. */
	@Transactional
	public boolean unsubscribeFromEmails(UUID token) {
		return users.findByUnsubscribeToken(token).map(user -> {
			user.unsubscribeFromEmails();
			return true;
		}).orElse(false);
	}

	@Transactional
	public User updateSettings(Jwt jwt, SettingsRequest request) {
		String zip = request.zip() == null || request.zip().isBlank() ? null : request.zip();
		if (zip != null && zipCodes.lookup(zip).isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown zip code " + zip);
		}
		User user = current(jwt);
		user.updateSettings(zip, request.radiusMiles(), request.emailsEnabled());
		return user;
	}

	/**
	 * Deletes the user's row; the database cascades to everything stored for them (followed artists, Spotify
	 * connection, email history ...) and clears their id from the audit log. Their Auth0 login stays, so signing in again
	 * starts a new, empty account.
	 */
	@Transactional
	public void delete(Jwt jwt) {
		users.findByAuth0Sub(jwt.getSubject()).ifPresent(user -> {
			users.delete(user);
			log.info("Deleted user {} at their request", user.getId());
		});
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
			throw new EmailNotVerifiedException();
		}
		String name = jwt.getClaimAsString(securityProperties.claim("name"));
		users.upsertFromIdentity(jwt.getSubject(), email, name);
		return users.findByAuth0Sub(jwt.getSubject()).orElseThrow();
	}

}
