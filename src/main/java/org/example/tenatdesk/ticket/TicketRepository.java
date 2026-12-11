package org.example.tenatdesk.ticket;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped, so transactional (see db/migration/README.md). Lookups by number are safe without
 * a tenant filter: RLS means "#42" can only ever match the current company's ticket #42.
 * Requester and assignee are fetched in the same query to avoid one extra query per ticket.
 */
@Transactional(readOnly = true)
public interface TicketRepository extends JpaRepository<Ticket, UUID>, JpaSpecificationExecutor<Ticket> {

    @EntityGraph(attributePaths = {"requester", "assignee"})
    Optional<Ticket> findByNumber(long number);

    @Override
    @EntityGraph(attributePaths = {"requester", "assignee"})
    Page<Ticket> findAll(Specification<Ticket> spec, Pageable pageable);
}
