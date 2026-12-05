package dev.tylermartin.nmf.spotify;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param redirectUri where Spotify sends users back after they connect; must be registered on the Spotify app
 * @param maxUsers how many users the Spotify app's development-mode allowlist holds
 * @param tokenEncryptionKey base64 AES-256 key for users' refresh tokens
 */
@Validated
@ConfigurationProperties("nmf.spotify")
public record SpotifyProperties(
		@NotBlank String clientId,
		@NotBlank String clientSecret,
		@NotBlank String apiUrl,
		@NotBlank String accountsUrl,
		@NotBlank String market,
		@NotBlank String redirectUri,
		@Positive int maxUsers,
		@NotBlank String tokenEncryptionKey) {
}
