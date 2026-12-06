package dev.tylermartin.nmf.playlists;

import dev.tylermartin.nmf.spotify.SpotifyProperties;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Stores a Spotify connection the way the connect flow would, with its refresh token encrypted for the user. */
public final class SpotifyConnections {

	private SpotifyConnections() {
	}

	public static void connect(JdbcClient jdbc, SpotifyProperties properties, long userId, String playlistId) {
		jdbc.sql("""
				INSERT INTO spotify_connections (user_id, spotify_user_id, refresh_token_ciphertext, scopes, playlist_id)
				VALUES (:user, 'spotify-user', :token, 'playlist-modify-private', :playlist)
				""")
			.param("user", userId)
			.param("token", new TokenCipher(properties).encrypt("refresh-token", userId))
			.param("playlist", playlistId)
			.update();
	}

}
