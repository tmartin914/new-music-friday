package dev.tylermartin.nmf.jobs;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/** {@code /internal/**} is for the scheduler only: no Auth0 tokens, just the shared secret. */
@Configuration
public class JobSecurityConfig {

	@Bean
	@Order(1)
	SecurityFilterChain jobSecurityFilterChain(HttpSecurity http, JobsProperties properties) throws Exception {
		return http.securityMatcher("/internal/**")
			.addFilterBefore(new JobSecretFilter(properties.secret()), AnonymousAuthenticationFilter.class)
			.authorizeHttpRequests(auth -> auth.anyRequest().hasRole("JOB_SCHEDULER"))
			.exceptionHandling(exceptions -> exceptions
				.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.csrf(csrf -> csrf.disable())
			.build();
	}

}
