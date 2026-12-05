package dev.tylermartin.nmf.playlists;

/** Published when a user connects (or reconnects) Spotify, inside the transaction that stored the connection. */
public record SpotifyConnected(Long userId) {
}
