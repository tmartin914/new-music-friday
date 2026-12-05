package dev.tylermartin.nmf.playlists;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "spotify_connections")
public class SpotifyConnection {

	private static final int MAX_ERROR_LENGTH = 500;

	@Id
	@Column(name = "user_id")
	private Long userId;

	@Column(name = "spotify_user_id", nullable = false)
	private String spotifyUserId;

	@Column(name = "display_name")
	private String displayName;

	@Column(name = "refresh_token_ciphertext", nullable = false)
	private byte[] refreshTokenCiphertext;

	@Column(nullable = false)
	private String scopes;

	@Column(name = "needs_reconnect", nullable = false)
	private boolean needsReconnect;

	@Column(name = "playlist_id")
	private String playlistId;

	@Column(name = "playlist_url")
	private String playlistUrl;

	@Column(name = "playlist_track_count")
	private Integer playlistTrackCount;

	@Column(name = "playlist_built_at")
	private Instant playlistBuiltAt;

	@Column(name = "last_error")
	private String lastError;

	@Column(name = "connected_at", nullable = false)
	private Instant connectedAt;

	@Column(name = "build_started_at", insertable = false, updatable = false)
	private Instant buildStartedAt;

	protected SpotifyConnection() {
	}

	SpotifyConnection(Long userId) {
		this.userId = userId;
	}

	/** A fresh sign-in; keeps the existing playlist so reconnecting doesn't create a duplicate. */
	void connect(String spotifyUserId, String displayName, byte[] refreshTokenCiphertext, String scopes, Instant now) {
		if (this.spotifyUserId != null && !this.spotifyUserId.equals(spotifyUserId)) {
			this.playlistId = null;
			this.playlistUrl = null;
			this.playlistTrackCount = null;
			this.playlistBuiltAt = null;
		}
		this.spotifyUserId = spotifyUserId;
		this.displayName = displayName;
		this.refreshTokenCiphertext = refreshTokenCiphertext;
		this.scopes = scopes;
		this.needsReconnect = false;
		this.lastError = null;
		this.connectedAt = now;
	}

	void rotateRefreshToken(byte[] ciphertext) {
		this.refreshTokenCiphertext = ciphertext;
	}

	void recordPlaylist(String id, String url, int trackCount, Instant builtAt) {
		this.playlistId = id;
		this.playlistUrl = url;
		this.playlistTrackCount = trackCount;
		this.playlistBuiltAt = builtAt;
		this.lastError = null;
	}

	void recordFailure(String error, boolean needsReconnect) {
		this.lastError = error == null || error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH);
		this.needsReconnect = this.needsReconnect || needsReconnect;
	}

	Map<String, Object> snapshot() {
		return Map.of("spotifyUserId", spotifyUserId, "scopes", scopes);
	}

	public Long getUserId() {
		return userId;
	}

	public String getSpotifyUserId() {
		return spotifyUserId;
	}

	public String getDisplayName() {
		return displayName;
	}

	byte[] getRefreshTokenCiphertext() {
		return refreshTokenCiphertext;
	}

	public String getScopes() {
		return scopes;
	}

	public boolean isNeedsReconnect() {
		return needsReconnect;
	}

	public String getPlaylistId() {
		return playlistId;
	}

	public String getPlaylistUrl() {
		return playlistUrl;
	}

	public Integer getPlaylistTrackCount() {
		return playlistTrackCount;
	}

	public Instant getPlaylistBuiltAt() {
		return playlistBuiltAt;
	}

	public String getLastError() {
		return lastError;
	}

	public Instant getConnectedAt() {
		return connectedAt;
	}

	/** Null when no build is running. */
	public Instant getBuildStartedAt() {
		return buildStartedAt;
	}

}
