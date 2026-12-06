package dev.tylermartin.nmf.subscriptions;

import java.time.Duration;

/** A user followed an artist they weren't following before (not published for bulk imports). */
public record ArtistFollowed(Long userId, Long artistId) {

	/**
	 * An artist someone else just followed (or a follow undone and redone) doesn't need fetching again if their releases
	 * were checked this recently.
	 */
	public static final Duration REFRESH_SKIP = Duration.ofHours(6);

}
