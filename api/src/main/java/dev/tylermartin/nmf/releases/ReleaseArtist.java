package dev.tylermartin.nmf.releases;

import dev.tylermartin.nmf.artists.Artist;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "release_artists")
public class ReleaseArtist {

	@EmbeddedId
	private Id id;

	@MapsId("releaseId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "release_id")
	private Release release;

	@MapsId("artistId")
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "artist_id")
	private Artist artist;

	@Column(nullable = false)
	private int position;

	protected ReleaseArtist() {
	}

	ReleaseArtist(Release release, Artist artist, int position) {
		this.id = new Id(release.getId(), artist.getId());
		this.release = release;
		this.artist = artist;
		this.position = position;
	}

	public Release getRelease() {
		return release;
	}

	public Artist getArtist() {
		return artist;
	}

	public int getPosition() {
		return position;
	}

	@Embeddable
	public static class Id implements Serializable {

		@Column(name = "release_id")
		private Long releaseId;

		@Column(name = "artist_id")
		private Long artistId;

		protected Id() {
		}

		Id(Long releaseId, Long artistId) {
			this.releaseId = releaseId;
			this.artistId = artistId;
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof Id that && Objects.equals(releaseId, that.releaseId)
					&& Objects.equals(artistId, that.artistId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(releaseId, artistId);
		}

	}

}
