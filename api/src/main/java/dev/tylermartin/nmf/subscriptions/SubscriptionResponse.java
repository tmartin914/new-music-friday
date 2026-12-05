package dev.tylermartin.nmf.subscriptions;

import dev.tylermartin.nmf.artists.Artist;
import java.time.Instant;

public record SubscriptionResponse(String spotifyId, String name, String imageUrl, String spotifyUrl,
		Instant subscribedAt) {

	static SubscriptionResponse from(Subscription subscription) {
		Artist artist = subscription.getArtist();
		return new SubscriptionResponse(artist.getSpotifyId(), artist.getName(), artist.getImageUrl(),
				artist.getSpotifyUrl(), subscription.getCreatedAt());
	}

}
