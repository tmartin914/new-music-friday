package dev.tylermartin.nmf.limits;

import java.time.Duration;

/**
 * Per-user limits on actions that spend the app's shared Spotify or Ticketmaster quota. Admins are exempt; other users
 * get these defaults unless an admin overrides them.
 */
public enum Limit {

	ARTIST_SEARCH("artist-search", 30, Duration.ofMinutes(1), "artist searches", "minute"),
	ARTIST_FOLLOW("artist-follow", 20, Duration.ofHours(24), "new artists followed", "24 hours"),
	PLAYLIST_UPDATE("playlist-update", 3, Duration.ofHours(24), "playlist updates", "24 hours"),
	CONCERT_CHECK("concert-check", 1, Duration.ofHours(24), "show checks", "24 hours");

	private final String key;
	private final int defaultMax;
	private final Duration window;
	private final String noun;
	private final String windowLabel;

	Limit(String key, int defaultMax, Duration window, String noun, String windowLabel) {
		this.key = key;
		this.defaultMax = defaultMax;
		this.window = window;
		this.noun = noun;
		this.windowLabel = windowLabel;
	}

	public String key() {
		return key;
	}

	public int defaultMax() {
		return defaultMax;
	}

	public Duration window() {
		return window;
	}

	/** e.g. "playlist updates per 24 hours" */
	public String description() {
		return noun + " per " + windowLabel;
	}

	String noun() {
		return noun;
	}

	String windowLabel() {
		return windowLabel;
	}

	static Limit fromKey(String key) {
		for (Limit limit : values()) {
			if (limit.key.equals(key)) {
				return limit;
			}
		}
		return null;
	}

}
