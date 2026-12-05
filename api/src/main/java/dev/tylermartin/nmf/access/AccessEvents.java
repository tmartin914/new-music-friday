package dev.tylermartin.nmf.access;

/** Published inside the transaction that made the change. */
public final class AccessEvents {

	private AccessEvents() {
	}

	public record Requested(Long requestId) {
	}

	public record Approved(Long requestId) {
	}

	/** Listeners must remove the user's Spotify connection in the same transaction. */
	public record Revoked(Long userId, Long adminId) {
	}

}
