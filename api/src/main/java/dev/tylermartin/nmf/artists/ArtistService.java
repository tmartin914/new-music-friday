package dev.tylermartin.nmf.artists;

import dev.tylermartin.nmf.spotify.SpotifyClient;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class ArtistService {

	private final ArtistRepository artists;
	private final SpotifyClient spotify;

	public ArtistService(ArtistRepository artists, SpotifyClient spotify) {
		this.artists = artists;
		this.spotify = spotify;
	}

	public List<ArtistResponse> search(String query) {
		return spotify.searchArtists(query).stream().map(ArtistResponse::from).toList();
	}

	/** Returns the stored artist, fetching it from Spotify the first time anyone subscribes; empty if Spotify doesn't know the ID. */
	public Optional<Artist> findOrFetch(String spotifyId) {
		Optional<Artist> stored = artists.findBySpotifyId(spotifyId);
		if (stored.isPresent()) {
			return stored;
		}
		return spotify.getArtist(spotifyId).map(artist -> {
			artists.upsert(artist.id(), artist.name(), artist.imageUrl());
			return artists.findBySpotifyId(artist.id()).orElseThrow();
		});
	}

}
