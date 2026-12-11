package org.example.tenatdesk.ticket;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands out the next ticket number for the current tenant: 1, 2, 3, ...
 * <p>
 * The single statement both creates the tenant's counter row (first ticket) and increments it.
 * Updating the row locks it until the surrounding transaction ends, so two concurrent creations
 * for the same company queue up instead of getting the same number. Different companies have
 * different rows and don't block each other. If the ticket insert fails, the increment rolls back
 * too, so numbers have no gaps.
 * <p>
 * {@code current_tenant_id()} comes from the transaction's tenant setting, so it can only ever
 * touch the current company's counter.
 */
@Component
public class TicketNumberAllocator {

    private static final String NEXT_NUMBER_SQL = """
            INSERT INTO ticket_counters (tenant_id, last_number)
            VALUES (current_tenant_id(), 1)
            ON CONFLICT (tenant_id) DO UPDATE SET last_number = ticket_counters.last_number + 1
            RETURNING last_number""";

    private final JdbcTemplate jdbc;

    public TicketNumberAllocator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Must run in the same transaction that inserts the ticket. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long next() {
        Long number = jdbc.queryForObject(NEXT_NUMBER_SQL, Long.class);
        if (number == null) {
            throw new IllegalStateException("Could not allocate a ticket number");
        }
        return number;
    }
}
