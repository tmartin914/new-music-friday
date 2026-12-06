package dev.tylermartin.nmf.spotify;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * A failed Spotify call. The problem detail is shown to users, so it's plain language and says the admin was told
 * ({@link SpotifyHttp} emails them); the technical reason is the exception message, for logs and admin alerts.
 */
public class SpotifyException extends ErrorResponseException {

	static final String USER_MESSAGE = "Spotify isn't working right now, so that didn't go through. We've been notified. "
			+ "Try again in a few minutes.";

	private final String reason;

	public SpotifyException(String reason, Throwable cause) {
		this(reason, USER_MESSAGE, cause);
	}

	protected SpotifyException(String reason, String userMessage, Throwable cause) {
		super(HttpStatus.BAD_GATEWAY, ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, userMessage), cause);
		this.reason = reason;
	}

	@Override
	public String getMessage() {
		return reason;
	}

}
