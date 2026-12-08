package org.example.tenatdesk.config;

import jakarta.persistence.EntityManagerFactory;
import org.example.tenatdesk.tenant.TenantAwareTransactionManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TenancyConfig {

    /** Replaces Spring Boot's default JpaTransactionManager (it backs off when this bean exists). */
    @Bean
    TenantAwareTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
        return new TenantAwareTransactionManager(entityManagerFactory);
    }
}
