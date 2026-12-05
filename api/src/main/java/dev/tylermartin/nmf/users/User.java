package dev.tylermartin.nmf.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "auth0_sub", nullable = false, unique = true, updatable = false)
	private String auth0Sub;

	@Column(nullable = false)
	private String email;

	private String name;

	private String zip;

	@Column(name = "radius_miles", nullable = false)
	private int radiusMiles;

	@Column(nullable = false)
	private boolean unsubscribed;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false, insertable = false)
	private Instant updatedAt;

	protected User() {
	}

	public Long getId() {
		return id;
	}

	public String getAuth0Sub() {
		return auth0Sub;
	}

	public String getEmail() {
		return email;
	}

	public String getName() {
		return name;
	}

	public String getZip() {
		return zip;
	}

	public int getRadiusMiles() {
		return radiusMiles;
	}

	public boolean isUnsubscribed() {
		return unsubscribed;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

}
