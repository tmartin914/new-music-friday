package dev.tylermartin.nmf.subscriptions;

import dev.tylermartin.nmf.artists.Artist;
import dev.tylermartin.nmf.artists.ArtistService;
import dev.tylermartin.nmf.limits.Limit;
import dev.tylermartin.nmf.limits.UsageLimits;
import dev.tylermartin.nmf.users.User;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Not transactional at the method level so Spotify calls don't hold a database connection. */
@Service
public class SubscriptionService {

	private final SubscriptionRepository subscriptions;
	private final ArtistService artistService;
	private final ApplicationEventPublisher events;
	private final UsageLimits limits;

	public SubscriptionService(SubscriptionRepository subscriptions, ArtistService artistService,
			ApplicationEventPublisher events, UsageLimits limits) {
		this.subscriptions = subscriptions;
		this.artistService = artistService;
		this.events = events;
		this.limits = limits;
	}

	@Transactional(readOnly = true)
	public List<SubscriptionResponse> list(User user) {
		return subscriptions.findAllForUser(user.getId()).stream().map(SubscriptionResponse::from).toList();
	}

	/**
	 * Idempotent: subscribing twice is a no-op. A new follow counts against the user's limit because each followed
	 * artist costs album calls on Friday and on a playlist build. The limit is checked before the artist lookup, and
	 * again under a lock when the follow is stored, so simultaneous follows can't both take the last one.
	 */
	public SubscriptionResponse subscribe(User user, String spotifyArtistId, boolean admin) {
		Optional<SubscriptionResponse> existing = artistService.findStored(spotifyArtistId)
			.flatMap(artist -> subscriptions.findForUser(user.getId(), artist.getId()))
			.map(SubscriptionResponse::from);
		if (existing.isPresent()) {
			return existing.get();
		}
		limits.check(user.getId(), admin, Limit.ARTIST_FOLLOW);
		Artist artist = artistService.findOrFetch(spotifyArtistId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown Spotify artist " + spotifyArtistId));
		boolean followed = limits.consumeIf(user.getId(), admin, Limit.ARTIST_FOLLOW,
				() -> subscriptions.insertIfAbsent(user.getId(), artist.getId()) > 0);
		if (followed) {
			events.publishEvent(new ArtistFollowed(user.getId(), artist.getId()));
		}
		return subscriptions.findForUser(user.getId(), artist.getId()).map(SubscriptionResponse::from).orElseThrow();
	}

	public void unsubscribe(User user, String spotifyArtistId) {
		subscriptions.deleteForUser(user.getId(), spotifyArtistId);
	}

	public ImportResponse importAll(User user, List<String> spotifyArtistIds) {
		int subscribed = 0;
		List<String> notFound = new ArrayList<>();
		for (String spotifyArtistId : new LinkedHashSet<>(spotifyArtistIds)) {
			Optional<Artist> artist = artistService.findOrFetch(spotifyArtistId);
			if (artist.isPresent()) {
				subscribe(user, artist.get());
				subscribed++;
			}
			else {
				notFound.add(spotifyArtistId);
			}
		}
		return new ImportResponse(subscribed, notFound);
	}

	private SubscriptionResponse subscribe(User user, Artist artist) {
		subscriptions.insertIfAbsent(user.getId(), artist.getId());
		return subscriptions.findForUser(user.getId(), artist.getId()).map(SubscriptionResponse::from).orElseThrow();
	}

}
