package dev.tylermartin.nmf.audit;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEntryRepository extends JpaRepository<AuditEntry, Long> {

	List<AuditEntry> findByTargetUserIdAndActionAndAtAfterOrderByAt(Long targetUserId, String action, Instant after);

}
