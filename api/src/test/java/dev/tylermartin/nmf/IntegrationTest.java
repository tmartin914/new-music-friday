package dev.tylermartin.nmf;

import static org.mockito.BDDMockito.given;

import dev.tylermartin.nmf.email.Mailer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Full application against a throwaway Postgres (Flyway runs the real migrations). Every value that would reach a real
 * service is overridden here, including anything in a local {@code .env}: Spotify points at an unreachable address,
 * mail is mocked, and tokens are decoded by a mock, so requests go through the real security filter chain and role
 * mapping without Auth0.
 */
@SpringBootTest(properties = {
		"AUTH0_DOMAIN=auth.test.invalid",
		"AUTH0_AUDIENCE=https://api.test",
		"SPOTIFY_CLIENT_ID=test-client",
		"SPOTIFY_CLIENT_SECRET=test-secret",
		"SPOTIFY_TOKEN_KEY=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
		"GMAIL_USER=sender@test.invalid",
		"GMAIL_APP_PASSWORD=unused",
		"ADMIN_EMAIL=admin@test.invalid",
		"JOBS_SECRET=" + IntegrationTest.JOBS_SECRET,
		"TICKETMASTER_API_KEY=test-key",
		"nmf.spotify.api-url=http://127.0.0.1:9",
		"nmf.spotify.accounts-url=http://127.0.0.1:9",
		"nmf.ticketmaster.api-url=http://127.0.0.1:9",
		"spring.docker.compose.enabled=false" })
@AutoConfigureMockMvc
public abstract class IntegrationTest {

	protected static final String JOBS_SECRET = "test-jobs-secret-at-least-32-characters";
	protected static final String ADMIN_TOKEN = "admin-token";
	protected static final String USER_TOKEN = "user-token";
	protected static final String ADMIN_SUB = "auth0|admin";
	protected static final String USER_SUB = "auth0|user";

	/** One container for every test class, even those whose extra mocks need their own application context. */
	@ServiceConnection
	static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

	static {
		postgres.start();
	}

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected JdbcClient jdbc;

	@MockitoBean
	protected JwtDecoder jwtDecoder;

	@MockitoBean
	protected Mailer mailer;

	@BeforeEach
	void resetDatabaseAndTokens() {
		String tables = jdbc.sql("""
				SELECT string_agg(format('%I', tablename), ', ') FROM pg_tables
				WHERE schemaname = 'public' AND tablename NOT IN ('flyway_schema_history', 'feature_flags')
				""").query(String.class).single();
		jdbc.sql("TRUNCATE " + tables + " RESTART IDENTITY CASCADE").update();
		jdbc.sql("UPDATE feature_flags SET enabled = (key = 'playlist-build')").update();

		given(jwtDecoder.decode(ADMIN_TOKEN)).willReturn(jwt(ADMIN_SUB, "admin@test.invalid", List.of("admin")));
		given(jwtDecoder.decode(USER_TOKEN)).willReturn(jwt(USER_SUB, "user@test.invalid", List.of()));
	}

	protected static String bearer(String token) {
		return "Bearer " + token;
	}

	/** Creates the user the token belongs to, as their first request would, and returns their id. */
	protected long userId(String sub) {
		String email = sub.equals(ADMIN_SUB) ? "admin@test.invalid" : "user@test.invalid";
		jdbc.sql("INSERT INTO users (auth0_sub, email) VALUES (:sub, :email) ON CONFLICT (auth0_sub) DO NOTHING")
			.param("sub", sub)
			.param("email", email)
			.update();
		return jdbc.sql("SELECT id FROM users WHERE auth0_sub = :sub").param("sub", sub).query(Long.class).single();
	}

	private static Jwt jwt(String sub, String email, List<String> roles) {
		String ns = "https://new-music-friday/";
		return Jwt.withTokenValue("token")
			.header("alg", "RS256")
			.subject(sub)
			.issuedAt(Instant.now())
			.expiresAt(Instant.now().plusSeconds(300))
			.claims(claims -> claims.putAll(Map.of(ns + "email", email, ns + "name", "Test " + sub, ns + "roles", roles)))
			.build();
	}

}
