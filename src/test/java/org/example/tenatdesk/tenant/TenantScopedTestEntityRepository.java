package org.example.tenatdesk.tenant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Like every tenant-scoped repository: transactional, so custom query methods also get the tenant. */
@Transactional(readOnly = true)
public interface TenantScopedTestEntityRepository extends JpaRepository<TenantScopedTestEntity, UUID> {
}
