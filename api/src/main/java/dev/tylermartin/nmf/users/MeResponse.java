package dev.tylermartin.nmf.users;

import java.util.Set;

public record MeResponse(
		Long id,
		String email,
		String name,
		String zip,
		int radiusMiles,
		boolean unsubscribed,
		Set<String> roles) {

	static MeResponse from(User user, Set<String> roles) {
		return new MeResponse(user.getId(), user.getEmail(), user.getName(), user.getZip(), user.getRadiusMiles(),
				user.isUnsubscribed(), roles);
	}

}
