package dev.tylermartin.nmf.jobs;

import static dev.tylermartin.nmf.spotify.FakeSpotify.album;
import static dev.tylermartin.nmf.spotify.FakeSpotify.albumTracks;
import static dev.tylermartin.nmf.spotify.FakeSpotify.artistReleases;
import static dev.tylermartin.nmf.spotify.FakeSpotify.requestsTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.tylermartin.nmf.IntegrationTest;
import dev.tylermartin.nmf.spotify.FakeSpotify;
import dev.tylermartin.nmf.spotify.SpotifyQuota;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Follows that couldn't check releases (Spotify had paused album lookups) get checked on a later scheduler call. */
class FollowCatchUpTest extends IntegrationTest {

	private static final ZoneId ZONE = ZoneId.of("America/New_York");

	@TestConfiguration
	static class Clocks {

		@Bean
		@Primary
		MovableClock movableClock() {
			return new MovableClock();
		}

	}

	/** Starts at noon on the coming Wednesday, so follows made at the real "now" come before it. */
	static class MovableClock extends Clock {

		private volatile Instant now = noonOn(DayOfWeek.WEDNESDAY);

		static Instant noonOn(DayOfWeek day) {
			return LocalDate.now(ZONE).with(TemporalAdjusters.nextOrSame(day)).atTime(12, 0).atZone(ZONE).toInstant();
		}

		void set(Instant instant) {
			now = instant;
		}

		@Override
		public ZoneId getZone() {
			return ZoneId.of("UTC");
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return Clock.fixed(now, zone);
		}

		@Override
		public Instant instant() {
			return now;
		}

	}

	@DynamicPropertySource
	static void spotifyUrls(DynamicPropertyRegistry registry) {
		FakeSpotify.register(registry);
	}

	@Autowired
	MovableClock clock;

	@Autowired
	SpotifyQuota quota;

	@BeforeEach
	void followTygaAndDrake() {
		FakeSpotify.reset(quota);
		clock.set(MovableClock.noonOn(DayOfWeek.WEDNESDAY));
		long user = userId(USER_SUB);
		jdbc.sql("""
				INSERT INTO artists (spotify_id, name, releases_checked_at) VALUES
				    ('tyga', 'Tyga', NULL),
				    ('drake', 'Drake', now())
				""").update();
		jdbc.sql("INSERT INTO subscriptions (user_id, artist_id) SELECT :user, id FROM artists")
			.param("user", user)
			.update();
	}

	@Test
	void checksArtistsWhoseFollowCouldntAndOnlyThem() throws Exception {
		String released = LocalDate.ofInstant(clock.instant(), ZONE).minusDays(2).toString();
		artistReleases("tyga", album("birky", released, "tyga"));
		albumTracks("birky", "tyga", "spotify:track:birky");

		catchUp().andExpect(jsonPath("$.artistsChecked").value(1)).andExpect(jsonPath("$.artistFailures").value(0));
		catchUp().andExpect(jsonPath("$.artistsChecked").value(0));

		assertThat(requestsTo("/v1/artists/tyga/albums")).hasSize(2);
		assertThat(requestsTo("/v1/artists/drake/albums")).isEmpty();
		assertThat(jdbc.sql("SELECT count(*) FROM releases WHERE spotify_album_id = 'birky'")
			.query(Integer.class)
			.single()).isEqualTo(1);
	}

	@Test
	void waitsWhileSpotifyHasPausedAlbumLookups() throws Exception {
		jdbc.sql("INSERT INTO spotify_rate_limits (endpoint, blocked_until) VALUES ('artist-albums', :until)")
			.param("until", Timestamp.from(clock.instant().plus(Duration.ofHours(3))))
			.update();

		catchUp().andExpect(jsonPath("$.artistsChecked").value(0))
			.andExpect(jsonPath("$.skipped").value("Spotify has paused album lookups"));
		assertThat(requestsTo("/v1/artists/tyga/albums")).isEmpty();
	}

	@Test
	void leavesTheAlbumQuotaForFridaysRun() throws Exception {
		clock.set(MovableClock.noonOn(DayOfWeek.THURSDAY));

		catchUp().andExpect(jsonPath("$.artistsChecked").value(0))
			.andExpect(jsonPath("$.skipped").value("The Friday run will check these artists"));
		assertThat(requestsTo("/v1/artists/tyga/albums")).isEmpty();
	}

	@Test
	void needsTheSchedulerSecret() throws Exception {
		mvc.perform(post("/internal/jobs/catch-up")).andExpect(status().isUnauthorized());
	}

	private org.springframework.test.web.servlet.ResultActions catchUp() throws Exception {
		return mvc.perform(post("/internal/jobs/catch-up").header("X-Job-Secret", JOBS_SECRET))
			.andExpect(status().isOk());
	}

}
