package dev.tylermartin.nmf.spotify;

import java.util.List;

public record SpotifyArtist(String id, String name, List<SpotifyImage> images) {

	public String imageUrl() {
		return SpotifyImage.pick(images);
	}

}
