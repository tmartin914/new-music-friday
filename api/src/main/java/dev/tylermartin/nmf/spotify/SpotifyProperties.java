package dev.tylermartin.nmf.spotify;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("nmf.spotify")
public record SpotifyProperties(
		@NotBlank String clientId,
		@NotBlank String clientSecret,
		@NotBlank String apiUrl,
		@NotBlank String accountsUrl,
		@NotBlank String market) {
}
