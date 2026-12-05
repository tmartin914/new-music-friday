package dev.tylermartin.nmf.subscriptions;

import dev.tylermartin.nmf.artists.SpotifyIds;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ImportRequest(
		@NotEmpty @Size(max = 500) List<@Pattern(regexp = SpotifyIds.PATTERN) String> spotifyArtistIds) {
}
