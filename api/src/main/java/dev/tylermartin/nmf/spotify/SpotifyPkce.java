package dev.tylermartin.nmf.spotify;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/** PKCE values for Spotify's authorization-code flow (required for apps created since 2025). */
public final class SpotifyPkce {

	private SpotifyPkce() {
	}

	public record Pair(String verifier, String challenge) {
	}

	public static Pair generate(SecureRandom random) {
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
			String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
			return new Pair(verifier, challenge);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

}