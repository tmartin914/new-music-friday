package dev.tylermartin.nmf.artists;

public final class SpotifyIds {

	/** Spotify IDs are 22 base-62 characters. */
	public static final String PATTERN = "^[0-9A-Za-z]{22}$";

	private SpotifyIds() {
	}

	public static String artistUrl(String spotifyId) {
		return "https://open.spotify.com/artist/" + spotifyId;
	}

}
