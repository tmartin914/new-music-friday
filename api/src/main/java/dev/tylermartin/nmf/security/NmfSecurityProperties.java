package dev.tylermartin.nmf.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param claimNamespace prefix of the custom claims the Auth0 post-login Action adds to access tokens
 * @param allowedOrigins browser origins allowed to call the API (the React app)
 */
@Validated
@ConfigurationProperties("nmf.security")
public record NmfSecurityProperties(@NotBlank String claimNamespace, @NotEmpty List<String> allowedOrigins) {

	public String claim(String name) {
		return claimNamespace + name;
	}

}
