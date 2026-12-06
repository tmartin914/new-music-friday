package dev.tylermartin.nmf.audit;

import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLog {

	private final AuditEntryRepository entries;

	AuditLog(AuditEntryRepository entries) {
		this.entries = entries;
	}

	/**
	 * Joins the caller's transaction so the audit row commits or rolls back with the change it describes.
	 * @param actorUserId null for the system
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(Long actorUserId, AuditAction action, Long targetUserId, Map<String, Object> before,
			Map<String, Object> after) {
		entries.save(new AuditEntry(actorUserId, action, targetUserId, before, after));
	}

}
