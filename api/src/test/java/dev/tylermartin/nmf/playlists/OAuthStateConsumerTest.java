package dev.tylermartin.nmf.playlists;

import static org.assertj.core.api.Assertions.assertThat;

import dev.tylermartin.nmf.IntegrationTest;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OAuthStateConsumerTest extends IntegrationTest {

	@Autowired
	OAuthStateRepository states;

	@Autowired
	OAuthStateConsumer consumer;

	@Test
	void consumeReturnsStoredCodeVerifier() {
		long userId = userId(USER_SUB);
		String state = "state-for-pkce-test";
		String verifier = "verifier-stored-on-row";
		states.save(new OAuthState(state, userId, Instant.now().plusSeconds(600), verifier));

		var session = consumer.consume(state);

		assertThat(session).isPresent();
		assertThat(session.get().userId()).isEqualTo(userId);
		assertThat(session.get().codeVerifier()).isEqualTo(verifier);
		assertThat(consumer.consume(state)).isEmpty();
	}

}