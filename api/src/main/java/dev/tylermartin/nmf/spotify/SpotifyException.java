package dev.tylermartin.nmf.spotify;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class SpotifyException extends ErrorResponseException {

	public SpotifyException(String detail, Throwable cause) {
		super(HttpStatus.BAD_GATEWAY, ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, detail), cause);
	}

}
