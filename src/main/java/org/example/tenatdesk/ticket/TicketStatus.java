package org.example.tenatdesk.ticket;

/**
 * <pre>
 * OPEN ⇄ PENDING ⇄ RESOLVED ─► CLOSED (final)
 *   ▲                  │
 *   └── customer replies to a RESOLVED ticket: back to OPEN
 * </pre>
 */
public enum TicketStatus {
    /** Needs attention from support. */
    OPEN,
    /** Waiting for the customer. */
    PENDING,
    /** Support considers it solved; the customer can still reply, which reopens it. */
    RESOLVED,
    /** Final: no more changes or comments. */
    CLOSED
}
