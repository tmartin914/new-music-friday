package dev.tylermartin.nmf.subscriptions;

import java.util.List;

/**
 * @param subscribed how many of the requested artists the user is now subscribed to
 * @param notFound IDs Spotify doesn't recognize
 */
public record ImportResponse(int subscribed, List<String> notFound) {
}
