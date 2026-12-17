package dev.tylermartin.nmf.playlists;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "spotify_oauth_states")
class OAuthState {

	@Id
	private String state;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(name = "code_verifier")
	private String codeVerifier;

	protected OAuthState() {
	}

	OAuthState(String state, Long userId, Instant expiresAt, String codeVerifier) {
		this.state = state;
		this.userId = userId;
		this.expiresAt = expiresAt;
		this.codeVerifier = codeVerifier;
	}

}
