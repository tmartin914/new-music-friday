package dev.tylermartin.nmf.spotify;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record SpotifyTrack(
		String uri,
		String name,
		@JsonProperty("disc_number") int discNumber,
		@JsonProperty("track_number") int trackNumber,
		List<SpotifyAlbum.ArtistRef> artists) {

	public List<String> artistIds() {
		return artists.stream().map(SpotifyAlbum.ArtistRef::id).toList();
	}

}
