package org.example.tenatdesk.audit;

public enum AuditAction {
    TICKET_CREATED,
    TICKET_UPDATED,      // one event per changed field (field/oldValue/newValue)
    TICKET_ASSIGNED,     // oldValue/newValue are user ids (null = unassigned)
    TICKET_DELETED,
    COMMENT_ADDED,
    USER_CREATED,
    USER_UPDATED         // role or enabled
}
