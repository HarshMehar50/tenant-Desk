package org.example.tenatdesk.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditEventResponse(
        UUID id,
        Instant at,
        UUID actorId,
        AuditAction action,
        String entityType,
        UUID entityId,
        String field,
        String oldValue,
        String newValue) {

    public static AuditEventResponse from(AuditEvent event) {
        return new AuditEventResponse(
                event.getId(),
                event.getCreatedAt(),
                event.getActorId(),
                event.getAction(),
                event.getEntityType(),
                event.getEntityId(),
                event.getField(),
                event.getOldValue(),
                event.getNewValue());
    }
}
