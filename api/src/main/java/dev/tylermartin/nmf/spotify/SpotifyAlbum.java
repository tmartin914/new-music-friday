package dev.tylermartin.nmf.spotify;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public record SpotifyAlbum(
		String id,
		String name,
		@JsonProperty("album_type") String albumType,
		@JsonProperty("total_tracks") int totalTracks,
		@JsonProperty("release_date") String releaseDate,
		@JsonProperty("release_date_precision") String releaseDatePrecision,
		List<SpotifyImage> images,
		List<ArtistRef> artists) {

	public record ArtistRef(String id, String name) {
	}

	public String imageUrl() {
		return SpotifyImage.pick(images);
	}

	/** Only releases with a full date count; "2026" or "2026-11" can't be placed in a week. */
	public Optional<LocalDate> releaseDay() {
		return "day".equals(releaseDatePrecision) ? Optional.of(LocalDate.parse(releaseDate)) : Optional.empty();
	}

	/** Earliest day the release date could mean, for deciding when to stop paging. */
	LocalDate earliestReleaseDay() {
		return switch (releaseDate.length()) {
			case 4 -> LocalDate.parse(releaseDate + "-01-01");
			case 7 -> LocalDate.parse(releaseDate + "-01");
			default -> LocalDate.parse(releaseDate);
		};
	}

	/** Position of the artist in the credits, or -1. */
	public int creditPosition(String artistId) {
		for (int i = 0; i < artists.size(); i++) {
			if (artists.get(i).id().equals(artistId)) {
				return i;
			}
		}
		return -1;
	}

}
