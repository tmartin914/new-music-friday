package dev.tylermartin.nmf.users;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** @param zip a US zip code, or null/blank to clear it */
public record SettingsRequest(
		@Pattern(regexp = "^(\\d{5})?$", message = "must be a 5-digit zip code") String zip,
		@NotNull @Min(5) @Max(250) Integer radiusMiles,
		@NotNull Boolean emailsEnabled) {
}
