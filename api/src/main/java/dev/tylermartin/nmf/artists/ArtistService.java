package dev.tylermartin.nmf.artists;

import dev.tylermartin.nmf.limits.Limit;
import dev.tylermartin.nmf.limits.UsageLimits;
import dev.tylermartin.nmf.spotify.SpotifyClient;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class ArtistService {

	private final ArtistRepository artists;
	private final SpotifyClient spotify;
	private final ArtistSearchCache searchCache;
	private final UsageLimits limits;

	public ArtistService(ArtistRepository artists, SpotifyClient spotify, ArtistSearchCache searchCache,
			UsageLimits limits) {
		this.artists = artists;
		this.spotify = spotify;
		this.searchCache = searchCache;
		this.limits = limits;
	}

	/** Cached results are free; only searches that reach Spotify count against the user's limit. */
	public List<ArtistResponse> search(String query, Long userId, boolean admin) {
		Optional<List<ArtistResponse>> cached = searchCache.get(query);
		if (cached.isPresent()) {
			return cached.get();
		}
		limits.consume(userId, admin, Limit.ARTIST_SEARCH);
		List<ArtistResponse> results = spotify.searchArtists(query).stream().map(ArtistResponse::from).toList();
		searchCache.put(query, results);
		return results;
	}

	public Optional<Artist> findStored(String spotifyId) {
		return artists.findBySpotifyId(spotifyId);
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
