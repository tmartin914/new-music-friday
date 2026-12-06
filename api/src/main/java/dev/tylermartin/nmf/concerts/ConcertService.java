package dev.tylermartin.nmf.concerts;

import dev.tylermartin.nmf.artists.Artist;
import dev.tylermartin.nmf.flags.Flag;
import dev.tylermartin.nmf.flags.FlagService;
import dev.tylermartin.nmf.geo.ZipCodes;
import dev.tylermartin.nmf.users.User;
import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Upcoming shows for followed artists. Each artist's US shows are fetched from Ticketmaster once and stored with the
 * venue's coordinates, so each user's shows are a distance query from their zip code rather than more API calls.
 */
@Service
public class ConcertService {

	private static final Logger log = LoggerFactory.getLogger(ConcertService.class);
	private static final Duration RECHECK_UNMATCHED = Duration.ofDays(30);
	private static final ZoneId ZONE = ZoneId.of("America/New_York");
	private static final double EARTH_RADIUS_MILES = 3958.8;

	/** Ticketmaster attaches themed nights, tribute acts and add-ons (parking, lounges) to the real artist. */
	private static final Pattern NOT_A_CONCERT = Pattern.compile(
			"\\b(tribute|vs\\.?|versus|dance (night|party)|party|brunch|karaoke|candlelight|experience|night of"
					+ "|silent disco|emo night|not a concert ticket|parking|upgrade|lounge)\\b",
			Pattern.CASE_INSENSITIVE);
	/** Premium-seat listings are real shows with a prefix, e.g. "Club Level Seating: Jhene Aiko". */
	private static final Pattern SEATING_PREFIX = Pattern.compile(
			"^[^:]*\\b(seating|seats|suites?|vip|package|premium|club level)\\b[^:]*:\\s*", Pattern.CASE_INSENSITIVE);

	/**
	 * @param showName the event's own title when it says more than the artist's name, otherwise null
	 * @param emailed whether it was already in one of the user's weekly emails
	 */
	public record Concert(String eventId, String artistName, String artistImageUrl, String showName, String url,
			LocalDate date, LocalTime time, String venue, String city, Instant onsaleAt, int distanceMiles,
			boolean emailed) {
	}

	public record RefreshResult(int artistsChecked, int artistsOnTicketmaster, int failures, int concerts) {
	}

	private final TicketmasterClient ticketmaster;
	private final TicketmasterProperties properties;
	private final JdbcClient jdbc;
	private final TransactionTemplate transaction;
	private final ZipCodes zipCodes;
	private final FlagService flags;
	private final Clock clock;

	ConcertService(TicketmasterClient ticketmaster, TicketmasterProperties properties, JdbcClient jdbc,
			TransactionTemplate transaction, ZipCodes zipCodes, FlagService flags, Clock clock) {
		this.ticketmaster = ticketmaster;
		this.properties = properties;
		this.jdbc = jdbc;
		this.transaction = transaction;
		this.zipCodes = zipCodes;
		this.flags = flags;
		this.clock = clock;
	}

	public boolean isConfigured() {
		return properties.isConfigured();
	}

	/** Replaces the stored shows for each artist. One artist failing doesn't stop the rest. */
	public RefreshResult refresh(List<Artist> artists) {
		if (!isConfigured()) {
			return new RefreshResult(0, 0, 0, 0);
		}
		int matched = 0;
		int failures = 0;
		int stored = 0;
		for (Artist artist : artists) {
			try {
				Optional<String> attractionId = attractionFor(artist);
				if (attractionId.isEmpty()) {
					markRefreshed(artist.getId());
					continue;
				}
				matched++;
				List<TicketmasterClient.Event> events = ticketmaster.upcomingUsEvents(attractionId.get())
					.stream()
					.filter(ConcertService::isRealConcert)
					.toList();
				transaction.executeWithoutResult(status -> {
					replace(artist.getId(), events);
					markRefreshed(artist.getId());
				});
				stored += events.size();
			}
			catch (RuntimeException e) {
				failures++;
				log.warn("Could not refresh concerts for {}: {}", artist.getName(), e.getMessage());
			}
		}
		LocalDate today = today();
		jdbc.sql("DELETE FROM concerts WHERE local_date < :today").param("today", Date.valueOf(today)).update();
		jdbc.sql("DELETE FROM concert_notifications WHERE local_date < :today").param("today", Date.valueOf(today)).update();
		log.info("Concerts: {} of {} artists on Ticketmaster, {} upcoming US shows stored, {} failed", matched,
				artists.size(), stored, failures);
		return new RefreshResult(artists.size(), matched, failures, stored);
	}

	/** Whether anyone has concerts turned on, so refreshing is worth the Ticketmaster calls. */
	public boolean isWanted() {
		return isConfigured() && flags.anyEnabled(Flag.CONCERTS);
	}

	public boolean isEnabledFor(User user) {
		return isConfigured() && flags.isEnabled(Flag.CONCERTS, user.getId());
	}

	/** The most recent check of any of the user's artists, or null if none has been checked. */
	public Instant lastCheckedFor(Long userId) {
		return jdbc.sql("""
				SELECT max(a.concerts_refreshed_at) FROM artists a
				JOIN subscriptions s ON s.artist_id = a.id AND s.user_id = :userId
				""")
			.param("userId", userId)
			.query(Timestamp.class)
			.optional()
			.map(Timestamp::toInstant)
			.orElse(null);
	}

	/**
	 * Shows by the user's artists within their radius, soonest first, one per artist, venue and day (Ticketmaster
	 * often lists a show several times). Empty if concerts are off for them or they haven't set a zip code.
	 * @param onlyUnannounced leave out shows already in one of their weekly emails
	 */
	public List<Concert> upcomingFor(User user, boolean onlyUnannounced) {
		var point = zipCodes.lookup(user.getZip());
		if (point.isEmpty() || !isEnabledFor(user)) {
			return List.of();
		}
		String distance = """
				%s * 2 * asin(sqrt(power(sin(radians(c.latitude - :lat) / 2), 2)
				    + cos(radians(:lat)) * cos(radians(c.latitude)) * power(sin(radians(c.longitude - :lon) / 2), 2)))
				""".formatted(EARTH_RADIUS_MILES);
		List<Row> rows = jdbc.sql("""
				SELECT * FROM (
				    SELECT c.event_id, c.artist_id, a.name AS artist_name, a.image_url, c.name, c.url, c.local_date,
				           c.local_time, c.venue_id, c.venue_name, c.city, c.onsale_at, %s AS distance,
				           EXISTS (SELECT 1 FROM concert_notifications n
				                   WHERE n.user_id = :userId AND n.event_id = c.event_id) AS emailed
				    FROM concerts c
				    JOIN subscriptions s ON s.artist_id = c.artist_id AND s.user_id = :userId
				    JOIN artists a ON a.id = c.artist_id
				    WHERE c.local_date >= :today
				) nearby
				WHERE distance <= :radius AND NOT (:onlyUnannounced AND emailed)
				ORDER BY local_date, local_time NULLS LAST, artist_name, event_id
				""".formatted(distance))
			.param("lat", point.get().latitude())
			.param("lon", point.get().longitude())
			.param("userId", user.getId())
			.param("today", Date.valueOf(today()))
			.param("onlyUnannounced", onlyUnannounced)
			.param("radius", user.getRadiusMiles())
			.query((rs, n) -> new Row(rs.getString("event_id"), rs.getLong("artist_id"), rs.getString("artist_name"),
					rs.getString("image_url"), rs.getString("name"), rs.getString("url"),
					rs.getDate("local_date").toLocalDate(),
					rs.getTime("local_time") == null ? null : rs.getTime("local_time").toLocalTime(),
					rs.getString("venue_id"), rs.getString("venue_name"), rs.getString("city"),
					rs.getTimestamp("onsale_at") == null ? null : rs.getTimestamp("onsale_at").toInstant(),
					rs.getDouble("distance"), rs.getBoolean("emailed")))
			.list();

		Map<String, Concert> unique = new LinkedHashMap<>();
		for (Row row : rows) {
			String key = row.artistId() + "|" + (row.venueId() == null ? row.venue() : row.venueId()) + "|" + row.date();
			unique.putIfAbsent(key, new Concert(row.eventId(), row.artistName(), row.imageUrl(),
					normalize(row.name()).equals(normalize(row.artistName())) ? null : row.name(), row.url(), row.date(),
					row.time(), row.venue(), row.city(), row.onsaleAt(), (int) Math.round(row.distance()), row.emailed()));
		}
		return List.copyOf(unique.values());
	}

	/** Records shows as included in the user's email so later emails skip them. */
	public void markAnnounced(Long userId, List<Concert> concerts) {
		transaction.executeWithoutResult(status -> concerts.forEach(concert -> jdbc.sql("""
				INSERT INTO concert_notifications (user_id, event_id, local_date) VALUES (:userId, :eventId, :date)
				ON CONFLICT (user_id, event_id) DO NOTHING
				""").param("userId", userId).param("eventId", concert.eventId()).param("date", Date.valueOf(concert.date()))
			.update()));
	}

	private record Row(String eventId, long artistId, String artistName, String imageUrl, String name, String url,
			LocalDate date, LocalTime time, String venueId, String venue, String city, Instant onsaleAt,
			double distance, boolean emailed) {
	}

	private void markRefreshed(Long artistId) {
		jdbc.sql("UPDATE artists SET concerts_refreshed_at = :at WHERE id = :id")
			.param("at", Timestamp.from(clock.instant()))
			.param("id", artistId)
			.update();
	}

	/**
	 * The artist's Ticketmaster attraction, preferring one that links to the artist's Spotify page, else an exact name
	 * match with the most upcoming events. Cached on the artist; a miss is retried after 30 days.
	 */
	private Optional<String> attractionFor(Artist artist) {
		var cached = jdbc.sql("SELECT ticketmaster_attraction_id, ticketmaster_checked_at FROM artists WHERE id = :id")
			.param("id", artist.getId())
			.query((rs, n) -> new Object[] { rs.getString(1), rs.getTimestamp(2) })
			.single();
		if (cached[0] != null) {
			return Optional.of((String) cached[0]);
		}
		Timestamp checkedAt = (Timestamp) cached[1];
		if (checkedAt != null && checkedAt.toInstant().isAfter(clock.instant().minus(RECHECK_UNMATCHED))) {
			return Optional.empty();
		}
		List<TicketmasterClient.Attraction> candidates = ticketmaster.searchAttractions(artist.getName());
		Optional<TicketmasterClient.Attraction> match = candidates.stream()
			.filter(candidate -> candidate.linksToSpotifyArtist(artist.getSpotifyId()))
			.findFirst()
			.or(() -> candidates.stream()
				.filter(candidate -> normalize(candidate.name()).equals(normalize(artist.getName())))
				.max(Comparator.comparingInt(TicketmasterClient.Attraction::upcomingTotal)));
		jdbc.sql("UPDATE artists SET ticketmaster_attraction_id = :attractionId, ticketmaster_checked_at = now() WHERE id = :id")
			.param("attractionId", match.map(TicketmasterClient.Attraction::id).orElse(null))
			.param("id", artist.getId())
			.update();
		return match.map(TicketmasterClient.Attraction::id);
	}

	private void replace(Long artistId, List<TicketmasterClient.Event> events) {
		jdbc.sql("DELETE FROM concerts WHERE artist_id = :artistId").param("artistId", artistId).update();
		for (TicketmasterClient.Event event : events) {
			TicketmasterClient.Venue venue = event.venue();
			TicketmasterClient.Start start = event.dates().start();
			boolean timeKnown = !start.timeTBA() && !start.noSpecificTime() && start.localTime() != null;
			jdbc.sql("""
					INSERT INTO concerts (artist_id, event_id, name, url, local_date, local_time, venue_id, venue_name,
					                      city, latitude, longitude, onsale_at)
					VALUES (:artistId, :eventId, :name, :url, :date, :time, :venueId, :venueName, :city, :lat, :lon, :onsale)
					ON CONFLICT (artist_id, event_id) DO NOTHING
					""")
				.param("artistId", artistId)
				.param("eventId", event.id())
				.param("name", event.name() == null ? "" : SEATING_PREFIX.matcher(event.name()).replaceFirst(""))
				.param("url", event.url())
				.param("date", Date.valueOf(LocalDate.parse(start.localDate())))
				.param("time", timeKnown ? Time.valueOf(LocalTime.parse(start.localTime())) : null)
				.param("venueId", venue.id())
				.param("venueName", venue.name() == null ? "TBA" : venue.name())
				.param("city", city(venue))
				.param("lat", Double.parseDouble(venue.location().latitude()))
				.param("lon", Double.parseDouble(venue.location().longitude()))
				.param("onsale", onsale(event))
				.update();
		}
	}

	/** Music events with a date, a venue location, not cancelled, and not a themed night or add-on. */
	private static boolean isRealConcert(TicketmasterClient.Event event) {
		TicketmasterClient.Venue venue = event.venue();
		return event.isMusic() && event.dates() != null && event.dates().start() != null
				&& event.dates().start().localDate() != null && venue != null && venue.location() != null
				&& venue.location().latitude() != null && venue.location().longitude() != null
				&& !(event.dates().status() != null && event.dates().status().code() != null
						&& event.dates().status().code().toLowerCase(Locale.ROOT).startsWith("cancel"))
				&& !NOT_A_CONCERT.matcher(event.name() == null ? "" : event.name()).find();
	}

	private static String city(TicketmasterClient.Venue venue) {
		String city = venue.city() == null ? null : venue.city().name();
		String state = venue.state() == null ? null : venue.state().stateCode();
		if (city == null) {
			return state;
		}
		return state == null ? city : city + ", " + state;
	}

	private static Timestamp onsale(TicketmasterClient.Event event) {
		if (event.sales() == null || event.sales().publicSale() == null || event.sales().publicSale().startTBD()
				|| event.sales().publicSale().startDateTime() == null) {
			return null;
		}
		try {
			return Timestamp.from(OffsetDateTime.parse(event.sales().publicSale().startDateTime()).toInstant());
		}
		catch (DateTimeParseException e) {
			return null;
		}
	}

	private LocalDate today() {
		return LocalDate.now(clock.withZone(ZONE));
	}

	private static String normalize(String text) {
		return text == null ? "" : Normalizer.normalize(text, Normalizer.Form.NFKD)
			.replaceAll("\\p{M}", "")
			.toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]", "");
	}

}
