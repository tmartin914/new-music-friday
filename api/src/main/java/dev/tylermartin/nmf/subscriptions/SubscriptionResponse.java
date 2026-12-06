package dev.tylermartin.nmf.subscriptions;

import dev.tylermartin.nmf.artists.Artist;
import java.time.Instant;

/** @param notice something the user should know about this follow, e.g. that its releases can't be checked yet */
public record SubscriptionResponse(String spotifyId, String name, String imageUrl, String spotifyUrl,
		Instant subscribedAt, String notice) {

	static SubscriptionResponse from(Subscription subscription) {
		Artist artist = subscription.getArtist();
		return new SubscriptionResponse(artist.getSpotifyId(), artist.getName(), artist.getImageUrl(),
				artist.getSpotifyUrl(), subscription.getCreatedAt(), null);
	}

	SubscriptionResponse withNotice(String notice) {
		return new SubscriptionResponse(spotifyId, name, imageUrl, spotifyUrl, subscribedAt, notice);
	}

}
