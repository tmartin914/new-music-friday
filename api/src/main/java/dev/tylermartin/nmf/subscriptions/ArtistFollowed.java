package dev.tylermartin.nmf.subscriptions;

/** A user followed an artist they weren't following before (not published for bulk imports). */
public record ArtistFollowed(Long userId, Long artistId) {
}
