package dev.tylermartin.nmf.playlists;

import dev.tylermartin.nmf.flags.Flag;
import dev.tylermartin.nmf.flags.FlagService;
import dev.tylermartin.nmf.limits.Limit;
import dev.tylermartin.nmf.limits.UsageLimits;
import dev.tylermartin.nmf.releases.ReleaseService;
import dev.tylermartin.nmf.spotify.SpotifyAuthorizationRevokedException;
import dev.tylermartin.nmf.spotify.SpotifyUserClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.server.ResponseStatusException;

/** Rebuilds the private "New Music Friday" playlist in a connected user's own Spotify account. */
@Service
public class PlaylistService {

	static final String NAME = "New Music Friday";
	private static final String DESCRIPTION = "Recent releases from the artists you follow on New Music Friday. Rebuilt every Friday.";

	/** A build holding the lease longer than this is assumed dead (e.g. the server restarted mid-build). */
	static final Duration BUILD_LEASE = Duration.ofMinutes(10);

	public record Playlist(String url, int trackCount) {
	}

	public static class BuildInProgressException extends ResponseStatusException {

		BuildInProgressException() {
			super(HttpStatus.CONFLICT, "Your playlist is already updating");
		}

	}

	private final SpotifyConnectionRepository connections;
	private final SpotifyUserClient client;
	private final TokenCipher cipher;
	private final ReleaseService releases;
	private final TransactionTemplate transaction;
	private final FlagService flags;
	private final UsageLimits limits;
	private final Clock clock;

	PlaylistService(SpotifyConnectionRepository connections, SpotifyUserClient client, TokenCipher cipher,
			ReleaseService releases, TransactionTemplate transaction, FlagService flags, UsageLimits limits,
			Clock clock) {
		this.connections = connections;
		this.client = client;
		this.cipher = cipher;
		this.releases = releases;
		this.transaction = transaction;
		this.flags = flags;
		this.limits = limits;
		this.clock = clock;
	}

	/** Users whose playlists the weekly run should rebuild. */
	public List<Long> connectedUserIds() {
		return connections.findAllByNeedsReconnectFalseOrderByUserId()
			.stream()
			.map(SpotifyConnection::getUserId)
			.filter(this::buildsEnabled)
			.toList();
	}

	/** The {@code playlist-build} flag lets an admin pause playlist building, e.g. while Spotify is rate limiting. */
	public boolean buildsEnabled(Long userId) {
		return flags.isEnabled(Flag.PLAYLIST_BUILD, userId);
	}

	/** The user's last successfully built playlist, if any. */
	public Optional<Playlist> current(Long userId) {
		return connections.findById(userId)
			.filter(connection -> connection.getPlaylistUrl() != null && !connection.isNeedsReconnect())
			.map(connection -> new Playlist(connection.getPlaylistUrl(), connection.getPlaylistTrackCount()));
	}

	/** Whether a build is running for the user. */
	public static boolean isBuilding(SpotifyConnection connection, Instant now) {
		return connection.getBuildStartedAt() != null && connection.getBuildStartedAt().isAfter(now.minus(BUILD_LEASE));
	}

	/** How many more updates the user may request now. */
	public UsageLimits.Allowance manualUpdateAllowance(Long userId, boolean admin) {
		return limits.allowance(userId, admin, Limit.PLAYLIST_UPDATE);
	}

	/**
	 * Checks the user may rebuild their playlist now, takes the build lease and uses one of their updates. The caller
	 * must run {@link #buildWithLease} and then {@link #releaseLease}.
	 */
	public void startManualBuild(Long userId, boolean admin) {
		SpotifyConnection connection = connections.findById(userId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Connect Spotify first"));
		if (connection.isNeedsReconnect()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Reconnect Spotify first");
		}
		if (!buildsEnabled(userId)) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Playlist updates are paused right now");
		}
		if (!tryLease(userId)) {
			throw new BuildInProgressException();
		}
		try {
			limits.consume(userId, admin, Limit.PLAYLIST_UPDATE);
		}
		catch (RuntimeException e) {
			releaseLease(userId);
			throw e;
		}
	}

	/** Takes the build lease; false if another build holds it. */
	public boolean tryLease(Long userId) {
		Instant now = clock.instant();
		return connections.startBuild(userId, now, now.minus(BUILD_LEASE)).isPresent();
	}

	public void releaseLease(Long userId) {
		connections.finishBuild(userId);
	}

	/** Records why a build stopped before the playlist was replaced. */
	public void recordBuildFailure(Long userId, String message) {
		update(userId, saved -> saved.recordFailure(message, false));
	}

	/** {@link #buildWithLease} that takes and releases the lease itself; throws if another build holds it. */
	public Playlist build(Long userId, LocalDate since, LocalDate until) {
		if (!tryLease(userId)) {
			throw new BuildInProgressException();
		}
		try {
			return buildWithLease(userId, since, until);
		}
		finally {
			releaseLease(userId);
		}
	}

	/**
	 * Replaces the playlist's contents with tracks from releases dated in (since, until], creating the playlist if it
	 * doesn't exist yet. The caller must hold the build lease, so two builds never interleave. Spotify calls happen
	 * outside transactions. Failures are recorded on the connection and rethrown; a revoked Spotify authorization also
	 * marks it as needing reconnection.
	 */
	public Playlist buildWithLease(Long userId, LocalDate since, LocalDate until) {
		SpotifyConnection connection = connections.findById(userId)
			.orElseThrow(() -> new IllegalStateException("User " + userId + " hasn't connected Spotify"));
		if (connection.isNeedsReconnect()) {
			throw new IllegalStateException("User " + userId + " needs to reconnect Spotify");
		}
		try {
			SpotifyUserClient.Tokens tokens = client
				.refresh(cipher.decrypt(connection.getRefreshTokenCiphertext(), userId));
			if (tokens.refreshToken() != null) {
				byte[] rotated = cipher.encrypt(tokens.refreshToken(), userId);
				update(userId, saved -> saved.rotateRefreshToken(rotated));
			}
			String accessToken = tokens.accessToken();
			releases.fetchMissingTracks(userId, since, until);
			List<String> uris = releases.playlistTrackUris(userId, since, until);
			SpotifyUserClient.Playlist playlist = Optional.ofNullable(connection.getPlaylistId())
				.flatMap(id -> client.getPlaylist(accessToken, id))
				.orElseGet(() -> client.createPlaylist(accessToken, NAME, DESCRIPTION));
			client.replaceItems(accessToken, playlist.id(), uris);
			update(userId, saved -> saved.recordPlaylist(playlist.id(), playlist.url(), uris.size(), clock.instant()));
			return new Playlist(playlist.url(), uris.size());
		}
		catch (SpotifyAuthorizationRevokedException e) {
			update(userId, saved -> saved.recordFailure("Spotify access was revoked; reconnect Spotify", true));
			throw e;
		}
		catch (RuntimeException e) {
			String message = e instanceof ErrorResponseException error && error.getBody().getDetail() != null
					? error.getBody().getDetail() : e.getMessage();
			update(userId, saved -> saved.recordFailure(message, false));
			throw e;
		}
	}

	/** Applies a change to the stored connection if it still exists (the user may have disconnected meanwhile). */
	private void update(Long userId, Consumer<SpotifyConnection> change) {
		transaction.executeWithoutResult(status -> connections.findById(userId).ifPresent(change));
	}

}
