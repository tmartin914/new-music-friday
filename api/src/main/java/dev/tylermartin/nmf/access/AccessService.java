package dev.tylermartin.nmf.access;

import dev.tylermartin.nmf.audit.AuditAction;
import dev.tylermartin.nmf.audit.AuditLog;
import dev.tylermartin.nmf.spotify.SpotifyProperties;
import dev.tylermartin.nmf.users.User;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Who may connect Spotify. Spotify's development mode only allows a hand-maintained allowlist of users, so each
 * approval corresponds to an entry the admin adds in the Spotify dashboard.
 */
@Service
public class AccessService {

	private static final Set<AccessRequest.Status> OPEN = EnumSet.of(AccessRequest.Status.PENDING,
			AccessRequest.Status.APPROVED);
	/** Postgres advisory lock key; any constant that no other single-key lock uses. */
	private static final long APPROVAL_LOCK = 0x4e4d46_41505052L;

	/** What a user sees about their own access. */
	public enum UserAccess {

		NONE, PENDING, APPROVED, DENIED, REVOKED

	}

	public record Overview(long slotsUsed, int slotLimit, List<AccessRequestResponse> requests) {
	}

	private final AccessRequestRepository requests;
	private final AuditLog audit;
	private final ApplicationEventPublisher events;
	private final SpotifyProperties spotify;
	private final JdbcClient jdbc;

	public AccessService(AccessRequestRepository requests, AuditLog audit, ApplicationEventPublisher events,
			SpotifyProperties spotify, JdbcClient jdbc) {
		this.requests = requests;
		this.audit = audit;
		this.events = events;
		this.spotify = spotify;
		this.jdbc = jdbc;
	}

	@Transactional(readOnly = true)
	public UserAccess accessFor(Long userId) {
		return requests.findFirstByUserIdOrderByIdDesc(userId)
			.map(request -> UserAccess.valueOf(request.getStatus().name()))
			.orElse(UserAccess.NONE);
	}

	@Transactional(readOnly = true)
	public boolean isApproved(Long userId) {
		return accessFor(userId) == UserAccess.APPROVED;
	}

	/** Idempotent: returns the user's open request if there is one. */
	@Transactional
	public UserAccess request(User user) {
		var open = requests.findFirstByUserIdAndStatusIn(user.getId(), OPEN);
		if (open.isPresent()) {
			return UserAccess.valueOf(open.get().getStatus().name());
		}
		AccessRequest request = requests.save(new AccessRequest(user));
		audit.record(user.getId(), AuditAction.SPOTIFY_ACCESS_REQUESTED, user.getId(), null, request.snapshot());
		events.publishEvent(new AccessEvents.Requested(request.getId()));
		return UserAccess.PENDING;
	}

	@Transactional(readOnly = true)
	public Overview overview() {
		return new Overview(slotsUsed(), spotify.maxUsers(), requests.findResponsesByStatusIn(OPEN));
	}

	public long slotsUsed() {
		return requests.countByStatus(AccessRequest.Status.APPROVED);
	}

	/** Serialized by a transaction-scoped lock, so two admins approving at once can't both take the last slot. */
	@Transactional
	public void approve(Long requestId, Long adminId) {
		jdbc.sql("SELECT pg_advisory_xact_lock(:key)").param("key", APPROVAL_LOCK).query().singleRow();
		if (slotsUsed() >= spotify.maxUsers()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT,
					"All " + spotify.maxUsers() + " Spotify slots are in use; revoke someone first");
		}
		decide(requestId, AccessRequest.Status.PENDING, AccessRequest.Status.APPROVED, adminId,
				AuditAction.SPOTIFY_ACCESS_APPROVED);
		events.publishEvent(new AccessEvents.Approved(requestId));
	}

	@Transactional
	public void deny(Long requestId, Long adminId) {
		decide(requestId, AccessRequest.Status.PENDING, AccessRequest.Status.DENIED, adminId,
				AuditAction.SPOTIFY_ACCESS_DENIED);
	}

	@Transactional
	public void revoke(Long requestId, Long adminId) {
		AccessRequest request = decide(requestId, AccessRequest.Status.APPROVED, AccessRequest.Status.REVOKED, adminId,
				AuditAction.SPOTIFY_ACCESS_REVOKED);
		events.publishEvent(new AccessEvents.Revoked(request.getUser().getId(), adminId));
	}

	private AccessRequest decide(Long requestId, AccessRequest.Status from, AccessRequest.Status to, Long adminId,
			AuditAction action) {
		AccessRequest request = requests.findById(requestId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No access request " + requestId));
		var before = request.snapshot();
		request.decide(from, to, adminId);
		audit.record(adminId, action, request.getUser().getId(), before, request.snapshot());
		return request;
	}

}
