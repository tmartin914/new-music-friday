package dev.tylermartin.nmf.email;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param from sending address (the Gmail account)
 * @param fromName display name on outgoing mail
 * @param adminEmail gets job failure alerts
 */
@Validated
@ConfigurationProperties("nmf.mail")
public record EmailProperties(@NotBlank @Email String from, @NotBlank String fromName, @NotBlank @Email String adminEmail) {
}
