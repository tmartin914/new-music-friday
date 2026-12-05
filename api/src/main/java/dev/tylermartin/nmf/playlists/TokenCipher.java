package dev.tylermartin.nmf.playlists;

import dev.tylermartin.nmf.spotify.SpotifyProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM for Spotify refresh tokens at rest. The user id is bound in as associated data, so a ciphertext copied to
 * another user's row won't decrypt. Layout: version byte, 12-byte IV, ciphertext with tag.
 */
@Component
class TokenCipher {

	private static final byte VERSION = 1;
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;

	private final SecretKey key;
	private final SecureRandom random = new SecureRandom();

	TokenCipher(SpotifyProperties properties) {
		byte[] raw = Base64.getDecoder().decode(properties.tokenEncryptionKey());
		if (raw.length != 32) {
			throw new IllegalStateException("SPOTIFY_TOKEN_KEY must be 32 bytes, base64 encoded");
		}
		this.key = new SecretKeySpec(raw, "AES");
	}

	byte[] encrypt(String plaintext, long userId) {
		byte[] iv = new byte[IV_BYTES];
		random.nextBytes(iv);
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
			cipher.updateAAD(aad(userId));
			byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
			return ByteBuffer.allocate(1 + IV_BYTES + ciphertext.length).put(VERSION).put(iv).put(ciphertext).array();
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("Token encryption failed", e);
		}
	}

	String decrypt(byte[] stored, long userId) {
		if (stored.length <= 1 + IV_BYTES || stored[0] != VERSION) {
			throw new IllegalStateException("Unrecognized token ciphertext");
		}
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, stored, 1, IV_BYTES));
			cipher.updateAAD(aad(userId));
			byte[] plaintext = cipher.doFinal(stored, 1 + IV_BYTES, stored.length - 1 - IV_BYTES);
			return new String(plaintext, StandardCharsets.UTF_8);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("Token decryption failed", e);
		}
	}

	private static byte[] aad(long userId) {
		return ("nmf-spotify-refresh-token:" + userId).getBytes(StandardCharsets.UTF_8);
	}

}
