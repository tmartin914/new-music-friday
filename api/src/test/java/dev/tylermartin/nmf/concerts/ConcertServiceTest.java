package dev.tylermartin.nmf.concerts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import dev.tylermartin.nmf.artists.Artist;
import dev.tylermartin.nmf.artists.ArtistRepository;
import dev.tylermartin.nmf.concerts.TicketmasterClient.Attraction;
import dev.tylermartin.nmf.concerts.TicketmasterClient.Event;
import dev.tylermartin.nmf.users.User;
import dev.tylermartin.nmf.users.UserRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class ConcertServiceTest extends IntegrationTest {

	private static final String SPOTIFY_ID = "spotify-artist-1";
	private static final String ATTRACTION_ID = "tm-right";
	/** Madison Square Garden, under a mile from zip 10001. */
	private static final String[] NYC = { "40.7505", "-73.9934" };
	/** About 190 miles from zip 10001. */
	private static final String[] BOSTON = { "42.3662", "-71.0621" };

	@MockitoBean
	TicketmasterClient ticketmaster;

	@Autowired
	ConcertService concerts;

	@Autowired
	ArtistRepository artists;

	@Autowired
	UserRepository users;

	private long userId;
	private Artist artist;
	private final LocalDate soon = LocalDate.now().plusDays(10);

	@BeforeEach
	void followArtistNearNyc() {
		userId = userId(USER_SUB);
		jdbc.sql("UPDATE users SET zip = '10001', radius_miles = 25 WHERE id = :id").param("id", userId).update();
		jdbc.sql("INSERT INTO flag_overrides (flag_key, user_id, enabled) VALUES ('concerts', :id, TRUE)")
			.param("id", userId)
			.update();
		long artistId = jdbc.sql("INSERT INTO artists (spotify_id, name) VALUES (:spotifyId, 'Beyoncé') RETURNING id")
			.param("spotifyId", SPOTIFY_ID)
			.query(Long.class)
			.single();
		jdbc.sql("INSERT INTO subscriptions (user_id, artist_id) VALUES (:userId, :artistId)")
			.param("userId", userId)
			.param("artistId", artistId)
			.update();
		artist = artists.findById(artistId).orElseThrow();
	}

	@Test
	void prefersTheAttractionLinkedToTheSpotifyArtistOverANameMatch() {
		given(ticketmaster.searchAttractions("Beyoncé")).willReturn(List.of(
				attraction("tm-impostor", "Beyonce", Map.of(), 50),
				attraction(ATTRACTION_ID, "Beyoncé (Official)", Map.of("spotify",
						List.of(new TicketmasterClient.Link("https://open.spotify.com/artist/" + SPOTIFY_ID))), 1)));
		given(ticketmaster.upcomingUsEvents(ATTRACTION_ID)).willReturn(List.of(event("e1", "Beyoncé", soon, NYC)));

		concerts.refresh(List.of(artist));

		verify(ticketmaster, never()).upcomingUsEvents("tm-impostor");
		assertThat(upcoming(false)).extracting(ConcertService.Concert::eventId).containsExactly("e1");
	}

	@Test
	void fallsBackToAnExactNameMatchIgnoringAccentsAndCase() {
		given(ticketmaster.searchAttractions("Beyoncé")).willReturn(List.of(
				attraction("tm-tribute", "Beyoncé Tribute Band", Map.of(), 9),
				attraction("tm-small", "BEYONCE", Map.of(), 1),
				attraction(ATTRACTION_ID, "beyonce", Map.of(), 5)));
		given(ticketmaster.upcomingUsEvents(ATTRACTION_ID)).willReturn(List.of(event("e1", "Beyoncé", soon, NYC)));

		concerts.refresh(List.of(artist));

		assertThat(upcoming(false)).hasSize(1);
	}

	@Test
	void keepsRealNearbyShowsOnce() {
		matchesAttraction();
		given(ticketmaster.upcomingUsEvents(ATTRACTION_ID)).willReturn(List.of(
				event("real", "Beyoncé", soon, NYC),
				event("real-relisted", "Beyoncé", soon, NYC),
				event("vip", "VIP Package: Beyoncé", soon.plusDays(1), NYC),
				event("tribute", "Crazy in Love: A Tribute to Beyoncé", soon, NYC),
				event("parking", "Parking: Beyoncé", soon, NYC),
				withSegment(event("sports", "Beyoncé", soon.plusDays(2), NYC), "Sports"),
				withStatus(event("cancelled", "Beyoncé", soon.plusDays(3), NYC), "cancelled"),
				event("boston", "Beyoncé", soon.plusDays(4), BOSTON),
				event("tour", "Renaissance World Tour", soon.plusDays(5), NYC)));

		var result = concerts.refresh(List.of(artist));
		List<ConcertService.Concert> shows = upcoming(false);

		assertThat(result.artistsOnTicketmaster()).isEqualTo(1);
		assertThat(shows).extracting(ConcertService.Concert::eventId).containsExactly("real", "vip", "tour");
		assertThat(shows.get(1).showName()).as("premium-seat prefix stripped, so it's just the artist").isNull();
		assertThat(shows.get(2).showName()).isEqualTo("Renaissance World Tour");
		assertThat(shows.get(0).venue()).isEqualTo("Venue real");
		assertThat(shows.get(0).city()).isEqualTo("New York, NY");
		assertThat(shows.get(0).time()).isEqualTo(LocalTime.of(20, 0));
		assertThat(shows.get(0).distanceMiles()).isZero();
	}

	@Test
	void widerRadiusReachesFartherShows() {
		matchesAttraction();
		given(ticketmaster.upcomingUsEvents(ATTRACTION_ID)).willReturn(List.of(event("boston", "Beyoncé", soon, BOSTON)));
		concerts.refresh(List.of(artist));
		assertThat(upcoming(false)).isEmpty();

		jdbc.sql("UPDATE users SET radius_miles = 250 WHERE id = :id").param("id", userId).update();
		assertThat(upcoming(false)).singleElement()
			.satisfies(show -> assertThat(show.distanceMiles()).isBetween(180, 220));
	}

	@Test
	void announcedShowsAreLeftOutOfLaterEmails() {
		matchesAttraction();
		given(ticketmaster.upcomingUsEvents(ATTRACTION_ID)).willReturn(List.of(event("e1", "Beyoncé", soon, NYC)));
		concerts.refresh(List.of(artist));

		assertThat(upcoming(false)).singleElement().satisfies(show -> assertThat(show.emailed()).isFalse());

		concerts.markAnnounced(userId, upcoming(true));

		assertThat(upcoming(true)).isEmpty();
		assertThat(upcoming(false)).as("still listed on the site").singleElement()
			.satisfies(show -> assertThat(show.emailed()).isTrue());
	}

	@Test
	void usersCheckTheirOwnArtistsOncePerDayAndSeeWhatsNew() throws Exception {
		matchesAttraction();
		given(ticketmaster.upcomingUsEvents(ATTRACTION_ID)).willReturn(List.of(event("e1", "Beyoncé", soon, NYC)));
		mvc.perform(get("/me/concerts").header("Authorization", bearer(USER_TOKEN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.concerts").isEmpty())
			.andExpect(jsonPath("$.checkedAt").doesNotExist())
			.andExpect(jsonPath("$.nextCheckAt").doesNotExist());

		mvc.perform(post("/me/concerts/check").header("Authorization", bearer(USER_TOKEN)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.artistsChecked").value(1))
			.andExpect(jsonPath("$.newNearby").value(1))
			.andExpect(jsonPath("$.result.concerts[0].eventId").value("e1"))
			.andExpect(jsonPath("$.result.concerts[0].emailed").value(false))
			.andExpect(jsonPath("$.result.checkedAt").exists())
			.andExpect(jsonPath("$.result.nextCheckAt").exists());

		mvc.perform(post("/me/concerts/check").header("Authorization", bearer(USER_TOKEN)))
			.andExpect(status().isTooManyRequests());
	}

	@Test
	void adminsCheckWithoutALimit() throws Exception {
		long adminId = userId(ADMIN_SUB);
		jdbc.sql("UPDATE users SET zip = '10001' WHERE id = :id").param("id", adminId).update();
		jdbc.sql("UPDATE feature_flags SET enabled = TRUE WHERE key = 'concerts'").update();
		jdbc.sql("INSERT INTO subscriptions (user_id, artist_id) VALUES (:userId, :artistId)")
			.param("userId", adminId)
			.param("artistId", artist.getId())
			.update();
		matchesAttraction();
		given(ticketmaster.upcomingUsEvents(ATTRACTION_ID)).willReturn(List.of(event("e1", "Beyoncé", soon, NYC)));

		for (int i = 0; i < 2; i++) {
			mvc.perform(post("/me/concerts/check").header("Authorization", bearer(ADMIN_TOKEN)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.newNearby").value(i == 0 ? 1 : 0))
				.andExpect(jsonPath("$.result.nextCheckAt").doesNotExist());
		}
	}

	@Test
	void nothingWithoutTheFlagOrAZip() {
		matchesAttraction();
		given(ticketmaster.upcomingUsEvents(ATTRACTION_ID)).willReturn(List.of(event("e1", "Beyoncé", soon, NYC)));
		concerts.refresh(List.of(artist));

		jdbc.sql("DELETE FROM flag_overrides").update();
		assertThat(upcoming(false)).isEmpty();

		jdbc.sql("UPDATE feature_flags SET enabled = TRUE WHERE key = 'concerts'").update();
		jdbc.sql("UPDATE users SET zip = NULL WHERE id = :id").param("id", userId).update();
		assertThat(upcoming(false)).isEmpty();
	}

	@Test
	void cachesTheMatchAndWaitsBeforeSearchingForUnmatchedArtistsAgain() {
		given(ticketmaster.searchAttractions(anyString())).willReturn(List.of(attraction("other", "Someone Else", Map.of(), 3)));

		concerts.refresh(List.of(artist));
		concerts.refresh(List.of(artist));

		verify(ticketmaster, times(1)).searchAttractions("Beyoncé");
		verify(ticketmaster, never()).upcomingUsEvents(anyString());
	}

	@Test
	void oneArtistFailingDoesNotStopTheRest() {
		given(ticketmaster.searchAttractions(anyString())).willThrow(new TicketmasterClient.TicketmasterException("boom", null));

		var result = concerts.refresh(List.of(artist));

		assertThat(result.failures()).isEqualTo(1);
	}

	private List<ConcertService.Concert> upcoming(boolean onlyUnannounced) {
		User user = users.findById(userId).orElseThrow();
		return concerts.upcomingFor(user, onlyUnannounced);
	}

	private void matchesAttraction() {
		given(ticketmaster.searchAttractions("Beyoncé")).willReturn(List.of(attraction(ATTRACTION_ID, "Beyoncé", Map.of(), 1)));
	}

	private static Attraction attraction(String id, String name, Map<String, List<TicketmasterClient.Link>> links,
			int upcoming) {
		return new Attraction(id, name, links, new TicketmasterClient.Upcoming(upcoming));
	}

	private static Event event(String id, String name, LocalDate date, String[] location) {
		var venue = new TicketmasterClient.Venue(location == NYC ? "venue-nyc" : "venue-" + id, "Venue " + id,
				new TicketmasterClient.City(location == NYC ? "New York" : "Boston"),
				new TicketmasterClient.State(location == NYC ? "NY" : "MA"),
				new TicketmasterClient.Location(location[0], location[1]));
		return new Event(id, name, "https://tickets.test/" + id,
				new TicketmasterClient.Dates(new TicketmasterClient.Start(date.toString(), "20:00:00", false, false),
						new TicketmasterClient.Status("onsale")),
				null, List.of(new TicketmasterClient.Classification(new TicketmasterClient.Segment("Music"))),
				new TicketmasterClient.EventDetails(List.of(venue)));
	}

	private static Event withSegment(Event event, String segment) {
		return new Event(event.id(), event.name(), event.url(), event.dates(), event.sales(),
				List.of(new TicketmasterClient.Classification(new TicketmasterClient.Segment(segment))), event.embedded());
	}

	private static Event withStatus(Event event, String status) {
		return new Event(event.id(), event.name(), event.url(),
				new TicketmasterClient.Dates(event.dates().start(), new TicketmasterClient.Status(status)), event.sales(),
				event.classifications(), event.embedded());
	}

}
