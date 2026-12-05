package dev.tylermartin.nmf.access;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AccessRequestRepository extends JpaRepository<AccessRequest, Long> {

	Optional<AccessRequest> findFirstByUserIdOrderByIdDesc(Long userId);

	Optional<AccessRequest> findFirstByUserIdAndStatusIn(Long userId, Collection<AccessRequest.Status> statuses);

	long countByStatus(AccessRequest.Status status);

	@Query("""
			SELECT new dev.tylermartin.nmf.access.AccessRequestResponse(
			    r.id, u.id, u.email, u.name, r.status, r.requestedAt, r.decidedAt,
			    CASE WHEN EXISTS (SELECT 1 FROM SpotifyConnection c WHERE c.userId = u.id) THEN true ELSE false END)
			FROM AccessRequest r JOIN r.user u
			WHERE r.status IN :statuses
			ORDER BY r.requestedAt
			""")
	List<AccessRequestResponse> findResponsesByStatusIn(Collection<AccessRequest.Status> statuses);

}
