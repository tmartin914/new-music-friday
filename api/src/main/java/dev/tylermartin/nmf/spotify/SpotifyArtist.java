package dev.tylermartin.nmf.spotify;

import java.util.Comparator;
import java.util.List;

public record SpotifyArtist(String id, String name, List<Image> images) {

	public record Image(String url, Integer width) {
	}

	/** Smallest image at least 300px wide (Spotify usually offers 640/320/160), else the largest available. */
	public String imageUrl() {
		if (images == null || images.isEmpty()) {
			return null;
		}
		Comparator<Image> byWidth = Comparator.comparing(image -> image.width() == null ? 0 : image.width());
		return images.stream()
			.filter(image -> image.width() != null && image.width() >= 300)
			.min(byWidth)
			.or(() -> images.stream().max(byWidth))
			.map(Image::url)
			.orElse(null);
	}

}
