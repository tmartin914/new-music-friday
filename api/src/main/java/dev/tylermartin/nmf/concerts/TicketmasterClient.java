package dev.tylermartin.nmf.concerts;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Ticketmaster Discovery API. The default key allows 5 requests per second and 5,000 per day. */
@Component
class TicketmasterClient {

	private static final Duration MIN_INTERVAL = Duration.ofMillis(250);
	private static final int MAX_ATTEMPTS = 3;

	private final RestClient client;
	private final TicketmasterProperties properties;
	private long lastCallNanos;

	TicketmasterClient(RestClient.Builder builder, TicketmasterProperties properties) {
		var requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
		requestFactory.setReadTimeout(Duration.ofSeconds(15));
		this.client = builder.clone().requestFactory(requestFactory).baseUrl(properties.apiUrl()).build();
		this.properties = properties;
	}

	List<Attraction> searchAttractions(String keyword) {
		AttractionSearch response = call(() -> client.get()
			.uri("/attractions.json?apikey={key}&keyword={keyword}&classificationName=music&size=20",
					properties.apiKey(), keyword)
			.retrieve()
			.body(AttractionSearch.class));
		return response.embedded() == null ? List.of() : response.embedded().attractions();
	}

	/** Upcoming US events for the attraction, soonest first. */
	List<Event> upcomingUsEvents(String attractionId) {
		EventSearch response = call(() -> client.get()
			.uri("/events.json?apikey={key}&attractionId={id}&countryCode=US&size=200&sort=date,asc", properties.apiKey(),
					attractionId)
			.retrieve()
			.body(EventSearch.class));
		return response.embedded() == null ? List.of() : response.embedded().events();
	}

	/** Spaces calls out to stay under the per-second limit and retries 429s with backoff. */
	private <T> T call(Supplier<T> request) {
		for (int attempt = 1;; attempt++) {
			throttle();
			try {
				return request.get();
			}
			catch (HttpClientErrorException.TooManyRequests e) {
				if (attempt >= MAX_ATTEMPTS) {
					throw new TicketmasterException("Ticketmaster rate limit hit", null);
				}
				sleep(Duration.ofSeconds(2L * attempt));
			}
			catch (HttpStatusCodeException e) {
				throw new TicketmasterException("Ticketmaster request failed: " + e.getStatusCode(), null);
			}
			catch (RestClientException e) {
				// The message and cause include the request URL, which carries the API key.
				throw new TicketmasterException("Ticketmaster request failed: " + e.getClass().getSimpleName(), null);
			}
		}
	}

	private synchronized void throttle() {
		long wait = lastCallNanos + MIN_INTERVAL.toNanos() - System.nanoTime();
		if (wait > 0) {
			sleep(Duration.ofNanos(wait));
		}
		lastCallNanos = System.nanoTime();
	}

	private static void sleep(Duration duration) {
		try {
			Thread.sleep(duration);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new TicketmasterException("Interrupted", e);
		}
	}

	static class TicketmasterException extends RuntimeException {

		TicketmasterException(String message, Throwable cause) {
			super(message, cause);
		}

	}

	record AttractionSearch(@JsonProperty("_embedded") Attractions embedded) {
	}

	record Attractions(List<Attraction> attractions) {
	}

	record Attraction(String id, String name, Map<String, List<Link>> externalLinks, Upcoming upcomingEvents) {

		boolean linksToSpotifyArtist(String spotifyId) {
			return externalLinks != null && externalLinks.getOrDefault("spotify", List.of())
				.stream()
				.anyMatch(link -> link.url() != null && link.url().contains(spotifyId));
		}

		int upcomingTotal() {
			return upcomingEvents == null ? 0 : upcomingEvents.total();
		}

	}

	record Link(String url) {
	}

	record Upcoming(@JsonProperty("_total") int total) {
	}

	record EventSearch(@JsonProperty("_embedded") Events embedded) {
	}

	record Events(List<Event> events) {
	}

	record Event(String id, String name, String url, Dates dates, Sales sales, List<Classification> classifications,
			@JsonProperty("_embedded") EventDetails embedded) {

		Venue venue() {
			return embedded == null || embedded.venues() == null || embedded.venues().isEmpty() ? null
					: embedded.venues().getFirst();
		}

		boolean isMusic() {
			return classifications != null && classifications.stream()
				.anyMatch(c -> c.segment() != null && "Music".equals(c.segment().name()));
		}

	}

	record Dates(Start start, Status status) {
	}

	record Start(String localDate, String localTime, boolean timeTBA, boolean noSpecificTime) {
	}

	record Status(String code) {
	}

	record Sales(@JsonProperty("public") PublicSale publicSale) {
	}

	record PublicSale(String startDateTime, boolean startTBD) {
	}

	record Classification(Segment segment) {
	}

	record Segment(String name) {
	}

	record EventDetails(List<Venue> venues) {
	}

	record Venue(String id, String name, City city, State state, Location location) {
	}

	record City(String name) {
	}

	record State(String stateCode) {
	}

	record Location(String latitude, String longitude) {
	}

}
