package dev.tylermartin.nmf.users;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** The web app recognizes {@link #TYPE} and asks the user to verify their email instead of showing an error. */
public class EmailNotVerifiedException extends ErrorResponseException {

	public static final URI TYPE = URI.create("https://new-music-friday/problems/email-not-verified");

	public EmailNotVerifiedException() {
		super(HttpStatus.FORBIDDEN, problem(), null);
	}

	private static ProblemDetail problem() {
		var problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
				"Verify your email address, then sign in again");
		problem.setType(TYPE);
		problem.setTitle("Email not verified");
		return problem;
	}

}
