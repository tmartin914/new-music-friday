package dev.tylermartin.nmf.artists;

import dev.tylermartin.nmf.spotify.SpotifyArtist;

public record ArtistResponse(String spotifyId, String name, String imageUrl, String spotifyUrl) {

	static ArtistResponse from(SpotifyArtist artist) {
		return new ArtistResponse(artist.id(), artist.name(), artist.imageUrl(), SpotifyIds.artistUrl(artist.id()));
	}

}
