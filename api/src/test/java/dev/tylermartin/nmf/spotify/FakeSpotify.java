package dev.tylermartin.nmf.spotify;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * A fake Spotify on localhost for integration tests. Responses are queued per path and served in order; the token
 * endpoint always succeeds; anything unqueued gets a 500. Register it with {@link #register} from a
 * {@code @DynamicPropertySource} and {@link #reset} before each test (after the database is truncated).
 */
public final class FakeSpotify {

	public record Response(int status, String body, Map<String, String> headers) {
	}

	public record Request(String method, String path, String query, String authorization, String body) {
	}

	private static final HttpServer server = start();
	private static final Map<String, Queue<Response>> responses = new ConcurrentHashMap<>();
	private static final List<Request> requests = new CopyOnWriteArrayList<>();

	private FakeSpotify() {
	}

	public static void register(DynamicPropertyRegistry registry) {
		String url = "http://127.0.0.1:" + server.getAddress().getPort();
		registry.add("nmf.spotify.api-url", () -> url + "/v1");
		registry.add("nmf.spotify.accounts-url", () -> url);
	}

	/** Clears queued responses and recorded requests, and the pauses the quota cached from earlier tests. */
	public static void reset(SpotifyQuota quota) {
		responses.clear();
		requests.clear();
		quota.reload();
	}

	public static void respond(String path, int status, String body) {
		respond(path, status, body, Map.of());
	}

	public static void respond(String path, int status, String body, Map<String, String> headers) {
		responses.computeIfAbsent(path, p -> new ArrayDeque<>()).add(new Response(status, body, headers));
	}

	public static List<Request> requestsTo(String path) {
		return requests.stream().filter(request -> request.path().equals(path)).toList();
	}

	/** Queues one artist-albums page (album + single groups) for integration tests. */
	public static void artistReleases(String artistId, String... albums) {
		respond("/v1/artists/" + artistId + "/albums", 200, albumPage(false, albums));
	}

	public static String album(String id, String releaseDate, String artistId) {
		String precision = switch (releaseDate.length()) {
			case 4 -> "year";
			case 7 -> "month";
			default -> "day";
		};
		return """
				{"id": "%s", "name": "%s", "album_type": "album", "total_tracks": 10, "release_date": "%s",
				 "release_date_precision": "%s", "images": [], "artists": [{"id": "%s", "name": "x"}]}
				""".formatted(id, id, releaseDate, precision, artistId);
	}

	public static String albumPage(boolean hasNext, String... albums) {
		return "{\"items\": [" + String.join(",", albums) + "], \"next\": "
				+ (hasNext ? "\"https://api.spotify.com/next\"" : "null") + "}";
	}

	/** One page of tracks, each credited to the artist. */
	public static void albumTracks(String albumId, String artistId, String... trackUris) {
		StringBuilder items = new StringBuilder();
		for (int i = 0; i < trackUris.length; i++) {
			items.append(i == 0 ? "" : ",").append("""
					{"uri": "%s", "name": "%s", "disc_number": 1, "track_number": %d,
					 "artists": [{"id": "%s", "name": "x"}]}
					""".formatted(trackUris[i], trackUris[i], i + 1, artistId));
		}
		respond("/v1/albums/" + albumId + "/tracks", 200, "{\"items\": [" + items + "], \"next\": null}");
	}

	private static Response tokenResponse(String body) {
		if (body.contains("grant_type=authorization_code")) {
			return new Response(200, """
					{"access_token": "user-token", "expires_in": 3600, "refresh_token": "refresh-token",
					 "scope": "playlist-modify-private playlist-read-private"}
					""", Map.of());
		}
		return new Response(200, "{\"access_token\": \"app-token\", \"expires_in\": 3600}", Map.of());
	}

	private static HttpServer start() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				String path = exchange.getRequestURI().getPath();
				String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
				requests.add(new Request(exchange.getRequestMethod(), path, exchange.getRequestURI().getQuery(),
						exchange.getRequestHeaders().getFirst("Authorization"), body));
				Response response = path.equals("/api/token") ? tokenResponse(body)
						: responses.getOrDefault(path, new ArrayDeque<>()).poll();
				if (response == null) {
					response = new Response(500, "{\"error\": \"no response queued for " + path + "\"}", Map.of());
				}
				byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "application/json");
				response.headers().forEach(exchange.getResponseHeaders()::add);
				exchange.sendResponseHeaders(response.status(), bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
			});
			server.start();
			return server;
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
