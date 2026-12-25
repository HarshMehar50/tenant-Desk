package org.example.tenatdesk.ratelimit;

import org.example.tenatdesk.common.metrics.TenantDeskMetrics;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/** {@code tenantdesk.rate-limit.enabled=false} removes rate limiting completely (no bean, no filter). */
@Configuration(proxyBeanMethods = false)
public class RateLimitConfig {

    @Bean
    @ConditionalOnProperty(prefix = "tenantdesk.rate-limit", name = "enabled", havingValue = "true", matchIfMissing = true)
    RateLimiter rateLimiter(RedisConnectionFactory connectionFactory, TenantDeskMetrics metrics) {
        if (!(connectionFactory instanceof LettuceConnectionFactory lettuce)) {
            throw new IllegalStateException("Rate limiting needs the Lettuce Redis client");
        }
        return new RateLimiter(lettuce, metrics);
    }
}
