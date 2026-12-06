package dev.tylermartin.nmf.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import dev.tylermartin.nmf.concerts.ConcertService;
import dev.tylermartin.nmf.users.User;
import dev.tylermartin.nmf.users.UserRepository;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class WeeklyDigestTest extends IntegrationTest {

	private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 4);

	@Autowired
	WeeklyDigest digest;

	@Autowired
	UserRepository users;

	private User user;

	@BeforeEach
	void userFollowingTwoArtists() {
		long userId = userId(USER_SUB);
		jdbc.sql("UPDATE users SET zip = '10001', radius_miles = 25 WHERE id = :id").param("id", userId).update();
		long sza = artist("sza", "SZA");
		long kendrick = artist("kendrick", "Kendrick Lamar");
		follow(userId, sza);
		follow(userId, kendrick);
		release("album-1", "SOS Deluxe", "ALBUM", 23, RUN_DATE.minusDays(1), List.of("SZA"), sza);
		release("single-1", "luther", "SINGLE", 1, RUN_DATE.minusDays(3), List.of("Kendrick Lamar", "SZA"), kendrick, sza);
		release("old-1", "Ctrl", "ALBUM", 14, RUN_DATE.minusDays(30), List.of("SZA"), sza);
		user = users.findById(userId).orElseThrow();
	}

	@Test
	void listsThisWeeksReleasesWithCollaborationsOnce() {
		WeeklyDigest.Email email = digest.build(user, RUN_DATE, 7, null, null);

		assertThat(email.releaseCount()).isEqualTo(2);
		assertThat(email.subject()).isEqualTo("New Music Friday: SZA, Kendrick Lamar");
		assertThat(email.html()).contains("SOS Deluxe", "23 tracks", "luther", "with SZA").doesNotContain("Ctrl");
		assertThat(email.html()).doesNotContain("Shows Near You", "Open Your Playlist");
		assertThat(email.text()).contains("Album: SOS Deluxe", "Single: luther (with SZA)");
		assertThat(email.unsubscribeUrl()).endsWith("/unsubscribe?token=" + user.getUnsubscribeToken());
	}

	@Test
	void includesPlaylistAndShowsWhenGiven() {
		var show = new ConcertService.Concert("ev1", "SZA", null, "SOS Tour", "https://tickets.test/ev1",
				RUN_DATE.plusDays(20), LocalTime.of(19, 30), "Barclays Center", "Brooklyn, NY",
				Instant.now().plus(3, ChronoUnit.DAYS), 5, false);

		WeeklyDigest.Email email = digest.build(user, RUN_DATE, 7,
				new WeeklyDigest.PlaylistLink("https://open.spotify.com/playlist/x", 12), List.of(show));

		assertThat(email.html()).contains("Open Your Playlist", "12 tracks", "Shows Near You",
				"Within 25 miles of 10001", "SOS Tour", "Barclays Center · Brooklyn, NY · 7:30 PM", "Tickets on sale",
				"https://tickets.test/ev1");
		assertThat(email.text()).contains("Shows near you", "SZA (SOS Tour) – Barclays Center · Brooklyn, NY · 7:30 PM");
		assertThat(email.html()).doesNotContain("No new shows");
	}

	@Test
	void saysSoWhenThereAreNoNewShowsNearby() {
		WeeklyDigest.Email email = digest.build(user, RUN_DATE, 7, null, List.of());

		assertThat(email.html()).contains("Shows Near You", "No new shows within 25 miles of 10001 this week.");
		assertThat(email.text()).contains("No new shows within 25 miles of 10001 this week.");
	}

	@Test
	void quietWeekStillSendsAnEmail() {
		WeeklyDigest.Email email = digest.build(user, RUN_DATE.plusDays(60), 7, null, null);

		assertThat(email.releaseCount()).isZero();
		assertThat(email.subject()).isEqualTo("New Music Friday: nothing new this week");
	}

	@Test
	void oneClickUnsubscribeWorksWithoutSigningIn() throws Exception {
		mvc.perform(post("/unsubscribe").param("token", user.getUnsubscribeToken().toString()))
			.andExpect(status().isOk());
		assertThat(users.findById(user.getId()).orElseThrow().isUnsubscribed()).isTrue();

		mvc.perform(post("/unsubscribe").param("token", UUID.randomUUID().toString())).andExpect(status().isOk());
	}

	private long artist(String spotifyId, String name) {
		return jdbc.sql("INSERT INTO artists (spotify_id, name) VALUES (:id, :name) RETURNING id")
			.param("id", spotifyId)
			.param("name", name)
			.query(Long.class)
			.single();
	}

	private void follow(long userId, long artistId) {
		jdbc.sql("INSERT INTO subscriptions (user_id, artist_id) VALUES (:u, :a)").param("u", userId).param("a", artistId).update();
	}

	private void release(String albumId, String name, String type, int tracks, LocalDate date, List<String> credits,
			long... artistIds) {
		long releaseId = jdbc.sql("""
				INSERT INTO releases (spotify_album_id, name, type, total_tracks, release_date, credited_artists)
				VALUES (:albumId, :name, :type, :tracks, :date, :credits) RETURNING id
				""")
			.param("albumId", albumId)
			.param("name", name)
			.param("type", type)
			.param("tracks", tracks)
			.param("date", Date.valueOf(date))
			.param("credits", credits.toArray(String[]::new))
			.query(Long.class)
			.single();
		for (int i = 0; i < artistIds.length; i++) {
			jdbc.sql("INSERT INTO release_artists (release_id, artist_id, position) VALUES (:r, :a, :p)")
				.param("r", releaseId)
				.param("a", artistIds[i])
				.param("p", i)
				.update();
		}
	}

}
