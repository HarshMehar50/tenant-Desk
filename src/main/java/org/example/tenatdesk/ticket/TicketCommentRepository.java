package org.example.tenatdesk.ticket;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Tenant-scoped, so transactional (see db/migration/README.md). */
@Transactional(readOnly = true)
public interface TicketCommentRepository extends JpaRepository<TicketComment, UUID> {

    /** Everything, for staff. */
    @EntityGraph(attributePaths = "author")
    List<TicketComment> findByTicketOrderByCreatedAtAsc(Ticket ticket);

    /** Public replies only, for customers. */
    @EntityGraph(attributePaths = "author")
    List<TicketComment> findByTicketAndInternalFalseOrderByCreatedAtAsc(Ticket ticket);
}
