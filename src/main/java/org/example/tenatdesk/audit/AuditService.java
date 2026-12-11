package org.example.tenatdesk.audit;

import org.example.tenatdesk.security.CurrentUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Writes audit events in the <em>caller's</em> transaction (MANDATORY), so the change and its audit
 * record are committed or rolled back together: there's never a change without history, or history
 * for a change that didn't happen.
 */
@Service
@Transactional(readOnly = true)
public class AuditService {

    /** Long text (e.g. a description) is cut so one edit can't produce a huge audit row. */
    static final int MAX_VALUE_LENGTH = 1000;

    private final AuditEventRepository events;

    public AuditService(AuditEventRepository events) {
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditAction action, String entityType, UUID entityId) {
        save(action, entityType, entityId, null, null, null);
    }

    /** Records a field change; does nothing if the value didn't actually change. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordChange(AuditAction action, String entityType, UUID entityId,
                             String field, Object oldValue, Object newValue) {
        if (Objects.equals(oldValue, newValue)) {
            return;
        }
        save(action, entityType, entityId, field, text(oldValue), text(newValue));
    }

    public List<AuditEvent> historyOf(String entityType, UUID entityId) {
        return events.findByEntityTypeAndEntityIdOrderByCreatedAtAsc(entityType, entityId);
    }

    public Page<AuditEvent> search(String entityType, UUID entityId, UUID actorId, Pageable pageable) {
        Specification<AuditEvent> spec = (root, query, cb) -> cb.conjunction();
        if (entityType != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("entityType"), entityType));
        }
        if (entityId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("entityId"), entityId));
        }
        if (actorId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("actorId"), actorId));
        }
        return events.findAll(spec, pageable);
    }

    private void save(AuditAction action, String entityType, UUID entityId,
                      String field, String oldValue, String newValue) {
        UUID actor = CurrentUser.findId().orElse(null);
        events.save(new AuditEvent(actor, action, entityType, entityId, field, oldValue, newValue));
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String text = value.toString();
        return text.length() <= MAX_VALUE_LENGTH ? text : text.substring(0, MAX_VALUE_LENGTH) + "…";
    }
}
