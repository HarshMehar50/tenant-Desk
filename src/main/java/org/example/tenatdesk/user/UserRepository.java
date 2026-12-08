package org.example.tenatdesk.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * No tenant filter in these queries on purpose: row-level security already limits every query
 * to the current tenant. {@code findByEmail} can't see another company's user with the same email.
 * <p>
 * {@code @Transactional} matters here: Spring Data only makes its built-in methods (findAll, findById, ...)
 * transactional, not custom query methods like {@code findByEmail}. Outside a transaction the tenant is never
 * sent to Postgres, so RLS would return nothing. Every tenant-scoped repository needs this annotation.
 */
@Transactional(readOnly = true)
public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
