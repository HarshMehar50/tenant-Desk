package org.example.tenatdesk.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Fills {@code @CreatedDate} / {@code @LastModifiedDate} on entities.
 * Kept out of the main application class so web-only test slices don't need JPA.
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing
public class JpaAuditingConfig {
}
