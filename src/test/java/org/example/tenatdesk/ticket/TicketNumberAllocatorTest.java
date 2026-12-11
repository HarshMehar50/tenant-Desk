package org.example.tenatdesk.ticket;

import org.example.tenatdesk.TestcontainersConfiguration;
import org.example.tenatdesk.tenant.TenantContext;
import org.example.tenatdesk.tenant.TenantService;
import org.example.tenatdesk.tenant.dto.CreateTenantRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class TicketNumberAllocatorTest {

    @Autowired
    TicketNumberAllocator allocator;
    @Autowired
    TenantService tenantService;
    @Autowired
    TransactionTemplate tx;

    @Test
    void concurrentAllocationsGetDistinctGaplessNumbers() throws Exception {
        UUID tenant = newTenant();
        int count = 20;

        List<Long> numbers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            List<Callable<Long>> tasks = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                tasks.add(() -> TenantContext.callAs(tenant, () -> tx.execute(status -> allocator.next())));
            }
            for (Future<Long> future : pool.invokeAll(tasks)) {
                numbers.add(future.get());
            }
        }

        assertThat(numbers).containsExactlyInAnyOrderElementsOf(LongStream.rangeClosed(1, count).boxed().toList());
    }

    @Test
    void eachTenantCountsFromOne() {
        UUID first = newTenant();
        UUID second = newTenant();

        assertThat(next(first)).isEqualTo(1);
        assertThat(next(first)).isEqualTo(2);
        assertThat(next(second)).isEqualTo(1);
        assertThat(next(first)).isEqualTo(3);
    }

    @Test
    void rolledBackAllocationIsReused() {
        UUID tenant = newTenant();
        assertThat(next(tenant)).isEqualTo(1);

        TenantContext.runAs(tenant, () -> tx.executeWithoutResult(status -> {
            allocator.next();
            status.setRollbackOnly();   // e.g. the ticket insert failed
        }));

        assertThat(next(tenant)).isEqualTo(2);
    }

    @Test
    void requiresSurroundingTransaction() {
        UUID tenant = newTenant();
        assertThatThrownBy(() -> TenantContext.runAs(tenant, allocator::next))
                .hasMessageContaining("mandatory");
    }

    private long next(UUID tenant) {
        return TenantContext.callAs(tenant, () -> tx.execute(status -> allocator.next()));
    }

    private UUID newTenant() {
        String slug = "n-" + UUID.randomUUID().toString().substring(0, 8);
        return tenantService.create(new CreateTenantRequest("Tenant " + slug, slug)).getId();
    }
}
