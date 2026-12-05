package dev.tylermartin.nmf.releases;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "releases")
public class Release {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "spotify_album_id", nullable = false, unique = true, updatable = false)
	private String spotifyAlbumId;

	@Column(nullable = false)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ReleaseType type;

	@Column(name = "total_tracks", nullable = false)
	private int totalTracks;

	@Column(name = "release_date", nullable = false)
	private LocalDate releaseDate;

	@Column(name = "image_url")
	private String imageUrl;

	/** Every credited artist's name in credit order, followed on New Music Friday or not. */
	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "credited_artists", nullable = false)
	private List<String> creditedArtists;

	@Column(name = "first_seen_at", nullable = false, insertable = false, updatable = false)
	private Instant firstSeenAt;

	@Column(name = "tracks_fetched_at")
	private Instant tracksFetchedAt;

	protected Release() {
	}

	Release(String spotifyAlbumId) {
		this.spotifyAlbumId = spotifyAlbumId;
	}

	void update(String name, ReleaseType type, int totalTracks, LocalDate releaseDate, String imageUrl,
			List<String> creditedArtists) {
		this.name = name;
		this.type = type;
		this.totalTracks = totalTracks;
		this.releaseDate = releaseDate;
		this.imageUrl = imageUrl;
		this.creditedArtists = List.copyOf(creditedArtists);
	}

	boolean hasTracks() {
		return tracksFetchedAt != null;
	}

	void markTracksFetched() {
		this.tracksFetchedAt = Instant.now();
	}

	public Long getId() {
		return id;
	}

	public String getSpotifyAlbumId() {
		return spotifyAlbumId;
	}

	public String getName() {
		return name;
	}

	public ReleaseType getType() {
		return type;
	}

	public int getTotalTracks() {
		return totalTracks;
	}

	public LocalDate getReleaseDate() {
		return releaseDate;
	}

	public String getImageUrl() {
		return imageUrl;
	}

	public List<String> getCreditedArtists() {
		return creditedArtists;
	}

	public String getSpotifyUrl() {
		return "https://open.spotify.com/album/" + spotifyAlbumId;
	}

}
