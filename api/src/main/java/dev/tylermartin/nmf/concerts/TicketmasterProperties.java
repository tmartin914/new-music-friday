package dev.tylermartin.nmf.concerts;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param apiKey Ticketmaster consumer key; concerts are skipped when blank */
@ConfigurationProperties(prefix = "nmf.ticketmaster")
public record TicketmasterProperties(String apiKey, String apiUrl) {

	public boolean isConfigured() {
		return apiKey != null && !apiKey.isBlank();
	}

}
