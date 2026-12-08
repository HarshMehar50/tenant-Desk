package org.example.tenatdesk.tenant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TenantScopedTestEntityRepository extends JpaRepository<TenantScopedTestEntity, UUID> {
}
