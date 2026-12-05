package dev.tylermartin.nmf.geo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ZipCodesTest {

	private final ZipCodes zipCodes = new ZipCodes();

	@Test
	void looksUpCentroids() {
		assertThat(zipCodes.lookup("10001")).hasValueSatisfying(point -> {
			assertThat(point.latitude()).isBetween(40.7, 40.8);
			assertThat(point.longitude()).isBetween(-74.1, -73.9);
		});
		assertThat(zipCodes.lookup("02108")).as("leading zero kept").isPresent();
	}

	@Test
	void unknownOrMissingZipIsEmpty() {
		assertThat(zipCodes.lookup("00000")).isEmpty();
		assertThat(zipCodes.lookup(null)).isEmpty();
	}

}
