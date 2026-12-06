package dev.tylermartin.nmf.jobs;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Authenticates the Cloudflare Worker's scheduled calls by a shared secret header. Deliberately not a bean. */
class JobSecretFilter extends OncePerRequestFilter {

	static final String HEADER = "X-Job-Secret";

	private final byte[] secret;

	JobSecretFilter(String secret) {
		this.secret = secret.getBytes(StandardCharsets.UTF_8);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String provided = request.getHeader(HEADER);
		if (provided != null && MessageDigest.isEqual(secret, provided.getBytes(StandardCharsets.UTF_8))) {
			var context = SecurityContextHolder.createEmptyContext();
			context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("job-scheduler", null,
					List.of(new SimpleGrantedAuthority("ROLE_JOB_SCHEDULER"))));
			SecurityContextHolder.setContext(context);
		}
		chain.doFilter(request, response);
	}

}
