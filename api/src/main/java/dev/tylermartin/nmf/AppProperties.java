package dev.tylermartin.nmf;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param webUrl public URL of the React app, for links in emails
 * @param apiUrl public URL of this API, for unsubscribe links
 */
@Validated
@ConfigurationProperties("nmf")
public record AppProperties(@NotBlank String webUrl, @NotBlank String apiUrl) {
}
