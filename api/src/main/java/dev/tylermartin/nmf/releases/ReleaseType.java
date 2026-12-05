package dev.tylermartin.nmf.releases;

public enum ReleaseType {

	ALBUM("Album"), EP("EP"), SINGLE("Single"), COMPILATION("Compilation");

	private static final int MIN_EP_TRACKS = 4;

	private final String label;

	ReleaseType(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}

	/** Spotify files EPs under "single"; call it an EP once it has 4+ tracks. */
	public static ReleaseType of(String spotifyAlbumType, int totalTracks) {
		return switch (spotifyAlbumType) {
			case "album" -> ALBUM;
			case "compilation" -> COMPILATION;
			default -> totalTracks >= MIN_EP_TRACKS ? EP : SINGLE;
		};
	}

}
