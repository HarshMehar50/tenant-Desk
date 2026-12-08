package org.example.tenatdesk.tenant;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Test-only tenant-scoped entity; its table comes from src/test/resources/db/testmigration. */
@Entity
@Table(name = "tenant_scoped_test_entity")
public class TenantScopedTestEntity extends TenantScopedEntity {

    private String name;

    protected TenantScopedTestEntity() {
    }

    public TenantScopedTestEntity(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
