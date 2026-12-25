package org.example.tenatdesk.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import org.example.tenatdesk.common.metrics.TenantDeskMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Token buckets stored in Redis, so every pod shares the same counters: a tenant's limit is the same
 * whether its requests hit one pod or ten.
 * <p>
 * A bucket holds {@code perMinute} tokens and refills continuously (perMinute tokens per minute), so short
 * bursts are allowed up to the limit, then requests are spaced out. Idle buckets expire from Redis.
 * <p>
 * <b>Fail-open:</b> if Redis is unreachable the request is allowed and a warning is logged. An outage of
 * the rate limiter should not take the whole API down; the cost is that limits aren't enforced meanwhile.
 * The connection is opened lazily, so the app also starts while Redis is down.
 */
public class RateLimiter implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);
    static final String KEY_PREFIX = "tenantdesk:rl:";

    private final LettuceConnectionFactory connectionFactory;
    private final TenantDeskMetrics metrics;
    private volatile ProxyManager<String> proxyManager;
    private volatile StatefulRedisConnection<String, byte[]> connection;

    public RateLimiter(LettuceConnectionFactory connectionFactory, TenantDeskMetrics metrics) {
        this.connectionFactory = connectionFactory;
        this.metrics = metrics;
    }

    /**
     * Takes one token from the bucket {@code key}. The limit is part of the Redis key, so changing a
     * tenant's plan (or the configured limits) starts a fresh bucket with the new size.
     */
    public Decision tryConsume(String key, int perMinute) {
        try {
            ConsumptionProbe probe = proxyManager().builder()
                    .build(KEY_PREFIX + key + ":" + perMinute, () -> configuration(perMinute))
                    .tryConsumeAndReturnRemaining(1);
            if (probe.isConsumed()) {
                return Decision.allowed(perMinute, probe.getRemainingTokens());
            }
            long retryAfter = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill() + 999_999_999));
            return Decision.rejected(perMinute, retryAfter);
        } catch (RuntimeException ex) {
            log.warn("Rate limiter unavailable, allowing request: {}", ex.toString());
            metrics.rateLimiterUnavailable();
            return Decision.notApplied();
        }
    }

    private static BucketConfiguration configuration(int perMinute) {
        return BucketConfiguration.builder()
                .addLimit(Bandwidth.builder().capacity(perMinute).refillGreedy(perMinute, Duration.ofMinutes(1)).build())
                .build();
    }

    private ProxyManager<String> proxyManager() {
        ProxyManager<String> current = proxyManager;
        if (current == null) {
            synchronized (this) {
                if (proxyManager == null) {
                    // same Redis client (host, password, TLS) Spring Data Redis is configured with
                    RedisClient client = (RedisClient) connectionFactory.getNativeClient();
                    connection = client.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
                    proxyManager = Bucket4jLettuce.casBasedBuilder(connection)
                            .expirationAfterWrite(ExpirationAfterWriteStrategy
                                    .basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(1)))
                            .build();
                }
                current = proxyManager;
            }
        }
        return current;
    }

    @Override
    public void destroy() {
        if (connection != null) {
            connection.close();
        }
    }

    /**
     * @param applied           false when the limiter couldn't run (Redis down): no headers are sent
     * @param retryAfterSeconds only for rejected requests
     */
    public record Decision(boolean applied, boolean allowed, int limit, long remaining, long retryAfterSeconds) {

        static Decision allowed(int limit, long remaining) {
            return new Decision(true, true, limit, remaining, 0);
        }

        static Decision rejected(int limit, long retryAfterSeconds) {
            return new Decision(true, false, limit, 0, retryAfterSeconds);
        }

        static Decision notApplied() {
            return new Decision(false, true, 0, 0, 0);
        }
    }
}
