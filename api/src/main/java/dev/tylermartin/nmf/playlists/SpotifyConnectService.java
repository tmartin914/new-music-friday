package dev.tylermartin.nmf.playlists;

import dev.tylermartin.nmf.AppProperties;
import dev.tylermartin.nmf.access.AccessEvents;
import dev.tylermartin.nmf.access.AccessService;
import dev.tylermartin.nmf.audit.AuditAction;
import dev.tylermartin.nmf.audit.AuditLog;
import dev.tylermartin.nmf.spotify.SpotifyException;
import dev.tylermartin.nmf.spotify.SpotifyPkce;
import dev.tylermartin.nmf.spotify.SpotifyUserClient;
import dev.tylermartin.nmf.users.User;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

/** The Spotify sign-in flow and the stored connection it produces. */
@Service
public class SpotifyConnectService {

	private static final Logger log = LoggerFactory.getLogger(SpotifyConnectService.class);
	private static final Duration STATE_TTL = Duration.ofMinutes(10);

	/** Value of the {@code spotify} query parameter on the redirect back to the web app. */
	enum Outcome {

		CONNECTED, CANCELLED, EXPIRED, NOT_APPROVED, NOT_ALLOWLISTED, REAUTHORIZE, ERROR

	}

	private final SpotifyUserClient client;
	private final SpotifyConnectionRepository connections;
	private final OAuthStateRepository states;
	private final OAuthStateConsumer stateConsumer;
	private final TokenCipher cipher;
	private final AccessService access;
	private final AuditLog audit;
	private final ApplicationEventPublisher events;
	private final TransactionTemplate transaction;
	private final AppProperties app;
	private final Clock clock;
	private final SecureRandom random = new SecureRandom();

	SpotifyConnectService(SpotifyUserClient client, SpotifyConnectionRepository connections, OAuthStateRepository states,
			OAuthStateConsumer stateConsumer, TokenCipher cipher, AccessService access, AuditLog audit,
			ApplicationEventPublisher events, TransactionTemplate transaction, AppProperties app, Clock clock) {
		this.client = client;
		this.connections = connections;
		this.states = states;
		this.stateConsumer = stateConsumer;
		this.cipher = cipher;
		this.access = access;
		this.audit = audit;
		this.events = events;
		this.transaction = transaction;
		this.app = app;
		this.clock = clock;
	}

	/** The Spotify sign-in URL for an approved user. */
	@Transactional
	public String connectUrl(User user) {
		if (!access.isApproved(user.getId())) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Spotify access hasn't been approved yet");
		}
		states.deleteExpired(clock.instant());
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		SpotifyPkce.Pair pkce = SpotifyPkce.generate(random);
		Instant expiresAt = clock.instant().plus(STATE_TTL);
		stateConsumer.insert(state, user.getId(), expiresAt, pkce.verifier());
		return client.authorizeUrl(state, pkce.challenge());
	}

	/** Handles Spotify's redirect and returns where to send the browser next. Never throws. */
	public String handleCallback(String code, String state, String error) {
		return UriComponentsBuilder.fromUriString(app.webUrl())
			.queryParam("spotify", outcome(code, state, error).name().toLowerCase().replace('_', '-'))
			.toUriString();
	}

	private Outcome outcome(String code, String state, String error) {
		if (state == null) {
			return Outcome.ERROR;
		}
		var consumed = stateConsumer.consume(state);
		if (consumed.isEmpty() || consumed.get().expiresAt().isBefore(clock.instant())) {
			return Outcome.EXPIRED;
		}
		var session = consumed.get();
		Long userId = session.userId();
		String codeVerifier = session.codeVerifier();
		if (codeVerifier == null || codeVerifier.isBlank()) {
			log.warn("Spotify connect for user {} missing PKCE verifier (start connect again)", userId);
			return Outcome.ERROR;
		}
		if (error != null || code == null) {
			return "access_denied".equals(error) ? Outcome.CANCELLED : Outcome.ERROR;
		}
		if (!access.isApproved(userId)) {
			return Outcome.NOT_APPROVED;
		}
		try {
			SpotifyUserClient.Tokens tokens = client.exchangeCode(code, codeVerifier);
			if (tokens.refreshToken() == null) {
				log.warn(
						"Spotify connect for user {} succeeded but omitted a refresh token (remove the app at spotify.com/account/apps and connect again)",
						userId);
				return Outcome.REAUTHORIZE;
			}
			String scope = effectiveScope(tokens.scope());
			if (!hasRequiredScopes(scope)) {
				log.warn("Spotify connect for user {} missing scopes ({})", userId, tokens.scope());
				return Outcome.ERROR;
			}
			SpotifyUserClient.Profile profile = client.me(tokens.accessToken());
			transaction.executeWithoutResult(status -> store(userId, profile, tokens, scope));
			return Outcome.CONNECTED;
		}
		catch (RuntimeException e) {
			if (isNotOnSpotifyAllowlist(e)) {
				log.warn("Spotify connect for user {} rejected: Spotify account not on the developer app allowlist", userId);
				return Outcome.NOT_ALLOWLISTED;
			}
			log.warn("Spotify connect failed for user {}: {}", userId, e.getMessage(), e);
			return Outcome.ERROR;
		}
	}

	private void store(Long userId, SpotifyUserClient.Profile profile, SpotifyUserClient.Tokens tokens, String scope) {
		SpotifyConnection connection = connections.findById(userId).orElseGet(() -> new SpotifyConnection(userId));
		Map<String, Object> before = connection.getSpotifyUserId() == null ? null : connection.snapshot();
		connection.connect(profile.id(), profile.displayName(), cipher.encrypt(tokens.refreshToken(), userId), scope,
				clock.instant());
		connections.save(connection);
		audit.record(userId, AuditAction.SPOTIFY_CONNECTED, userId, before, connection.snapshot());
		events.publishEvent(new SpotifyConnected(userId));
	}

	@Transactional
	public void disconnect(User user) {
		remove(user.getId(), user.getId());
	}

	@EventListener
	@Transactional
	void onAccessRevoked(AccessEvents.Revoked event) {
		remove(event.userId(), event.adminId());
	}

	private void remove(Long userId, Long actorId) {
		connections.findById(userId).ifPresent(connection -> {
			connections.delete(connection);
			audit.record(actorId, AuditAction.SPOTIFY_DISCONNECTED, userId, connection.snapshot(), null);
		});
	}

	private static String effectiveScope(String granted) {
		return granted == null || granted.isBlank() ? SpotifyUserClient.SCOPES : granted;
	}

	private static boolean hasRequiredScopes(String granted) {
		var grantedScopes = Arrays.asList(granted.split(" "));
		return grantedScopes.containsAll(Arrays.asList(SpotifyUserClient.SCOPES.split(" ")));
	}

	private static boolean isNotOnSpotifyAllowlist(Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			if (cause instanceof SpotifyException spotify && spotify.getMessage().contains("User Management")) {
				return true;
			}
		}
		return false;
	}

}
