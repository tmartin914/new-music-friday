package dev.tylermartin.nmf.jobs;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param secret shared secret the scheduler sends in the {@code X-Job-Secret} header
 * @param zone time zone that decides which day a run belongs to
 * @param emailLookbackDays the email lists releases from this many days, ending on the run date
 * @param releaseLookbackDays how far back to fetch and store releases (the playlist will use these)
 */
@Validated
@ConfigurationProperties("nmf.jobs")
public record JobsProperties(
		@NotBlank @Size(min = 32) String secret,
		@NotNull ZoneId zone,
		@Positive int emailLookbackDays,
		@Positive int releaseLookbackDays) {

	/** The date a run started now belongs to. */
	public LocalDate today(Clock clock) {
		return LocalDate.now(clock.withZone(zone));
	}

	/** The start of the playlist and release window ending on {@code runDate}. */
	public LocalDate releasesSince(LocalDate runDate) {
		return runDate.minusDays(releaseLookbackDays);
	}

	/** Midnight at the start of {@code day} in {@link #zone}. */
	public Instant startOfDay(LocalDate day) {
		return day.atStartOfDay(zone).toInstant();
	}

	/** {@code day} when it is a Friday, otherwise the Friday before it. */
	public LocalDate latestFriday(LocalDate day) {
		int daysSinceFriday = (day.getDayOfWeek().getValue() - DayOfWeek.FRIDAY.getValue() + 7) % 7;
		return day.minusDays(daysSinceFriday);
	}

}
