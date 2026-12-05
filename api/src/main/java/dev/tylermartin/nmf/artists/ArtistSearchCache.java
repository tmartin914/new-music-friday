package dev.tylermartin.nmf.artists;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Spotify artist search results by normalized query. Most searches repeat ("drake", "sza"), and a cached answer costs
 * no Spotify quota. Stored in Postgres rather than memory because the free host sleeps and restarts often.
 */
@Component
public class ArtistSearchCache {

	static final Duration TTL = Duration.ofHours(24);
	private static final TypeReference<List<ArtistResponse>> RESULTS = new TypeReference<>() {
	};

	private final JdbcClient jdbc;
	private final JsonMapper json;
	private final Clock clock;

	ArtistSearchCache(JdbcClient jdbc, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
	}

	/** "  Taylor   SWIFT " and "taylor swift" share an entry. */
	static String normalize(String query) {
		return query.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	Optional<List<ArtistResponse>> get(String query) {
		return jdbc.sql("SELECT results::text FROM artist_search_cache WHERE query = :query AND fetched_at > :freshAfter")
			.param("query", normalize(query))
			.param("freshAfter", Timestamp.from(clock.instant().minus(TTL)))
			.query(String.class)
			.optional()
			.map(results -> json.readValue(results, RESULTS));
	}

	void put(String query, List<ArtistResponse> results) {
		jdbc.sql("""
				INSERT INTO artist_search_cache (query, results, fetched_at) VALUES (:query, CAST(:results AS jsonb), :at)
				ON CONFLICT (query) DO UPDATE SET results = EXCLUDED.results, fetched_at = EXCLUDED.fetched_at
				""")
			.param("query", normalize(query))
			.param("results", json.writeValueAsString(results))
			.param("at", Timestamp.from(clock.instant()))
			.update();
	}

	public int prune() {
		return jdbc.sql("DELETE FROM artist_search_cache WHERE fetched_at < :before")
			.param("before", Timestamp.from(clock.instant().minus(TTL)))
			.update();
	}

}
