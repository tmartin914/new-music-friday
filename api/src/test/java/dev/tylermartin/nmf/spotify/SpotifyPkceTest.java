package dev.tylermartin.nmf.spotify;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import org.junit.jupiter.api.Test;

class SpotifyPkceTest {

	@Test
	void challengeIsTheSha256OfTheVerifier() {
		SpotifyPkce.Pair pair = SpotifyPkce.generate(new SecureRandom());
		assertThat(pair.verifier()).matches("^[\\w\\-._~]+$");
		assertThat(pair.challenge()).isNotEqualTo(pair.verifier());
		SpotifyPkce.Pair again = SpotifyPkce.generate(new SecureRandom());
		assertThat(again.verifier()).isNotEqualTo(pair.verifier());
	}

}