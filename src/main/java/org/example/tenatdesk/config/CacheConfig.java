package org.example.tenatdesk.config;

import org.example.tenatdesk.tenant.TenantLookup;
import org.example.tenatdesk.tenant.TenantSnapshot;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.time.Duration;

/**
 * Redis-backed caching (ElastiCache in production).
 * <ul>
 *   <li>Keys: {@code tenantdesk:cache:<cache>::<key>}, e.g. {@code tenantdesk:cache:tenants::<tenant id>}.
 *       Tenant-specific data is always keyed by tenant id, so entries can never be mixed up between tenants.</li>
 *   <li>Values are JSON of a specific record type, not Java serialization.</li>
 *   <li>Transaction-aware: puts and evictions made inside a transaction happen after it commits.</li>
 *   <li>If Redis is unavailable, cache errors are logged and the app falls back to the database
 *       instead of failing the request.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    static final String KEY_PREFIX = "tenantdesk:cache:";
    static final Duration TENANT_TTL = Duration.ofMinutes(5);

    @Bean
    RedisCacheManagerBuilderCustomizer redisCaches() {
        return builder -> builder
                .transactionAware()
                .withCacheConfiguration(TenantLookup.CACHE, RedisCacheConfiguration.defaultCacheConfig()
                        .prefixCacheNameWith(KEY_PREFIX)
                        .entryTtl(TENANT_TTL)
                        .disableCachingNullValues()
                        .serializeValuesWith(SerializationPair.fromSerializer(
                                new JacksonJsonRedisSerializer<>(TenantSnapshot.class))));
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }
}
