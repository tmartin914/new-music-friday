package dev.tylermartin.nmf.access;

import java.time.Instant;

/** @param connected whether the user has connected their Spotify account */
public record AccessRequestResponse(Long id, Long userId, String email, String name, AccessRequest.Status status,
		Instant requestedAt, Instant decidedAt, boolean connected) {
}
