package org.example.tenatdesk.common.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Business metrics, exported at {@code /actuator/prometheus} next to Spring Boot's built-in ones
 * (HTTP latency, JVM, Hikari pool, cache hits, ...).
 * <p>
 * <b>No tenant id tags.</b> A label per tenant would create one time series per tenant per metric and
 * overwhelm Prometheus as tenants grow. Tags here have a small, fixed set of values (plan, outcome, ...);
 * per-tenant numbers come from the database or from logs (every log line carries the tenant id).
 */
@Component
public class TenantDeskMetrics {

    private final MeterRegistry registry;

    public TenantDeskMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** {@code tenantdesk_auth_logins_total{type="user|platform", outcome="success|failure"}} */
    public void login(String type, boolean success) {
        Counter.builder("tenantdesk.auth.logins")
                .description("Login attempts")
                .tag("type", type)
                .tag("outcome", success ? "success" : "failure")
                .register(registry)
                .increment();
    }

    /** {@code tenantdesk_tickets_opened_total{priority=...}}, counted once the ticket is committed.
     * (Not "created": Prometheus reserves the _created suffix and would drop it.) */
    public void ticketCreated(String priority) {
        Runnable increment = () -> Counter.builder("tenantdesk.tickets.opened")
                .description("Tickets created")
                .tag("priority", priority)
                .register(registry)
                .increment();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    increment.run();
                }
            });
        } else {
            increment.run();
        }
    }

    /** {@code tenantdesk_ratelimit_rejected_total{scope="tenant|auth", plan="FREE|PRO|none"}} */
    public void rateLimited(String scope, String plan) {
        Counter.builder("tenantdesk.ratelimit.rejected")
                .description("Requests rejected with 429")
                .tag("scope", scope)
                .tag("plan", plan)
                .register(registry)
                .increment();
    }

    /** {@code tenantdesk_ratelimit_unavailable_total}: Redis errors; requests were let through (fail-open). */
    public void rateLimiterUnavailable() {
        registry.counter("tenantdesk.ratelimit.unavailable").increment();
    }
}
