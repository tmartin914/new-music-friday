package dev.tylermartin.nmf.flags;

/** Flags the code checks. Each has a row in {@code feature_flags} (seeded by migration). */
public enum Flag {

	CONCERTS("concerts"), PLAYLIST_BUILD("playlist-build");

	private final String key;

	Flag(String key) {
		this.key = key;
	}

	public String key() {
		return key;
	}

}
