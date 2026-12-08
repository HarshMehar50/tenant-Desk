package org.example.tenatdesk.common.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Test-only entity; its table comes from src/test/resources/db/testmigration. */
@Entity
@Table(name = "audited_test_entity")
public class AuditedTestEntity extends BaseEntity {

    private String name;

    protected AuditedTestEntity() {
    }

    public AuditedTestEntity(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
