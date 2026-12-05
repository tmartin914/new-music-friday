package dev.tylermartin.nmf.users;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

	Optional<User> findByAuth0Sub(String auth0Sub);

	/** Insert-or-refresh in one statement so concurrent first requests from a new user can't race. */
	@Modifying(clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			INSERT INTO users (auth0_sub, email, name)
			VALUES (:auth0Sub, :email, :name)
			ON CONFLICT (auth0_sub) DO UPDATE
			    SET email = EXCLUDED.email, name = EXCLUDED.name, updated_at = now()
			    WHERE users.email IS DISTINCT FROM EXCLUDED.email
			       OR users.name IS DISTINCT FROM EXCLUDED.name
			""")
	void upsertFromIdentity(String auth0Sub, String email, String name);

}
