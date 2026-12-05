package dev.tylermartin.nmf.concerts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class TicketmasterClientTest {

	private static final String KEY = "secret-test-key";

	private HttpServer server;
	private final Queue<Integer> statuses = new ArrayDeque<>();
	private final List<String> queries = new ArrayList<>();
	private String body = "{}";
	private TicketmasterClient client;

	@BeforeEach
	void startServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			queries.add(exchange.getRequestURI().getPath() + "?" + exchange.getRequestURI().getQuery());
			int status = statuses.isEmpty() ? 200 : statuses.remove();
			byte[] bytes = (status == 200 ? body : "{}").getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		client = clientFor("http://127.0.0.1:" + server.getAddress().getPort());
	}

	@AfterEach
	void stopServer() {
		server.stop(0);
	}

	@Test
	void parsesAttractionsWithSpotifyLinks() {
		body = """
				{"_embedded": {"attractions": [{
				  "id": "K8vZ917CWUf", "name": "MIKE.", "type": "attraction",
				  "externalLinks": {"spotify": [{"url": "https://open.spotify.com/artist/5G9kmDLg3OeUyj8KVBLzbu"}]},
				  "upcomingEvents": {"_total": 2, "ticketmaster": 2}
				}]}, "page": {"size": 20}}
				""";

		List<TicketmasterClient.Attraction> attractions = client.searchAttractions("mike.");

		assertThat(attractions).singleElement().satisfies(attraction -> {
			assertThat(attraction.linksToSpotifyArtist("5G9kmDLg3OeUyj8KVBLzbu")).isTrue();
			assertThat(attraction.linksToSpotifyArtist("someone-else")).isFalse();
			assertThat(attraction.upcomingTotal()).isEqualTo(2);
		});
		assertThat(queries).singleElement()
			.asString()
			.startsWith("/attractions.json?")
			.contains("keyword=mike.", "classificationName=music");
	}

	@Test
	void parsesEventsWithVenueLocationAndPublicSale() {
		body = """
				{"_embedded": {"events": [{
				  "id": "ev1", "name": "MIKE.", "url": "https://www.ticketmaster.com/event/ev1",
				  "dates": {"start": {"localDate": "2027-07-10", "localTime": "20:00:00", "timeTBA": false,
				            "noSpecificTime": false}, "status": {"code": "onsale"}},
				  "sales": {"public": {"startDateTime": "2026-12-12T15:00:00Z", "startTBD": false}},
				  "classifications": [{"primary": true, "segment": {"id": "x", "name": "Music"}}],
				  "_embedded": {"venues": [{"id": "KovZpZA7AAEA", "name": "Madison Square Garden",
				    "city": {"name": "New York"}, "state": {"stateCode": "NY"},
				    "location": {"longitude": "-73.99160060", "latitude": "40.74970620"}}]}
				}]}}
				""";

		List<TicketmasterClient.Event> events = client.upcomingUsEvents("K8vZ917CWUf");

		assertThat(events).singleElement().satisfies(event -> {
			assertThat(event.isMusic()).isTrue();
			assertThat(event.sales().publicSale().startDateTime()).isEqualTo("2026-12-12T15:00:00Z");
			assertThat(event.venue().name()).isEqualTo("Madison Square Garden");
			assertThat(event.venue().location().latitude()).isEqualTo("40.74970620");
			assertThat(event.dates().start().localTime()).isEqualTo("20:00:00");
		});
		assertThat(queries).singleElement().asString().contains("attractionId=K8vZ917CWUf", "countryCode=US");
	}

	@Test
	void noResultsIsAnEmptyList() {
		body = "{\"page\": {\"totalElements\": 0}}";
		assertThat(client.upcomingUsEvents("nothing")).isEmpty();
	}

	@Test
	void retriesRateLimitedRequests() {
		statuses.add(429);
		body = "{\"_embedded\": {\"attractions\": [{\"id\": \"a\", \"name\": \"A\"}]}}";

		assertThat(client.searchAttractions("A")).hasSize(1);
		assertThat(queries).hasSize(2);
	}

	@Test
	void errorsNeverIncludeTheApiKey() {
		statuses.add(500);
		var httpError = catchThrowableOfType(TicketmasterClient.TicketmasterException.class,
				() -> client.searchAttractions("A"));
		var networkError = catchThrowableOfType(TicketmasterClient.TicketmasterException.class,
				() -> clientFor("http://127.0.0.1:9").searchAttractions("A"));

		for (var error : List.of(httpError, networkError)) {
			assertThat(error.getMessage()).doesNotContain(KEY);
			assertThat(error.getCause()).as("causes carry the request URL").isNull();
		}
	}

	private static TicketmasterClient clientFor(String url) {
		return new TicketmasterClient(RestClient.builder(), new TicketmasterProperties(KEY, url));
	}

}
