package dev.tylermartin.nmf.spotify;

/** The user's refresh token no longer works (they removed the app in Spotify, or it expired); they must reconnect. */
public class SpotifyAuthorizationRevokedException extends RuntimeException {

	public SpotifyAuthorizationRevokedException(Throwable cause) {
		super("Spotify access was revoked; the user needs to reconnect", cause);
	}

}
