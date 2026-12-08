package org.example.tenatdesk.common.persistence;

import org.example.tenatdesk.TestcontainersConfiguration;
import org.example.tenatdesk.config.JpaAuditingConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class BaseEntityTest {

    @Autowired
    TestEntityManager em;

    @Test
    void persistAssignsIdVersionAndTimestamps() {
        Instant before = Instant.now();

        AuditedTestEntity saved = em.persistFlushFind(new AuditedTestEntity("first"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getId().version()).isEqualTo(7);
        assertThat(saved.getVersion()).isZero();
        assertThat(saved.getCreatedAt()).isAfterOrEqualTo(before.minusSeconds(1));
        assertThat(saved.getUpdatedAt()).isNotNull();
    }

    @Test
    void updateBumpsVersionAndUpdatedAtButNotCreatedAt() throws InterruptedException {
        AuditedTestEntity entity = em.persistFlushFind(new AuditedTestEntity("first"));
        Instant createdAt = entity.getCreatedAt();
        Instant firstUpdate = entity.getUpdatedAt();

        Thread.sleep(5);
        entity.setName("second");
        em.flush();
        em.clear();
        AuditedTestEntity reloaded = em.find(AuditedTestEntity.class, entity.getId());

        assertThat(reloaded.getVersion()).isEqualTo(1);
        assertThat(reloaded.getCreatedAt()).isEqualTo(createdAt);
        assertThat(reloaded.getUpdatedAt()).isAfter(firstUpdate);
    }

    @Test
    void equalityIsById() {
        AuditedTestEntity a = em.persistFlushFind(new AuditedTestEntity("a"));
        AuditedTestEntity sameRow = em.find(AuditedTestEntity.class, a.getId());

        assertThat(sameRow).isEqualTo(a);
        assertThat(new AuditedTestEntity("x")).isNotEqualTo(new AuditedTestEntity("x"));
    }
}
