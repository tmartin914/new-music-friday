package dev.tylermartin.nmf.artists;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "artists")
public class Artist {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "spotify_id", nullable = false, unique = true, updatable = false)
	private String spotifyId;

	@Column(nullable = false)
	private String name;

	@Column(name = "image_url")
	private String imageUrl;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false, insertable = false)
	private Instant updatedAt;

	@Column(name = "releases_checked_at", insertable = false, updatable = false)
	private Instant releasesCheckedAt;

	protected Artist() {
	}

	public Long getId() {
		return id;
	}

	public String getSpotifyId() {
		return spotifyId;
	}

	public String getName() {
		return name;
	}

	public String getImageUrl() {
		return imageUrl;
	}

	/** Null if never checked. */
	public Instant getReleasesCheckedAt() {
		return releasesCheckedAt;
	}

	public String getSpotifyUrl() {
		return SpotifyIds.artistUrl(spotifyId);
	}

}
