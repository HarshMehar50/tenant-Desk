package org.example.tenatdesk;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Real Postgres and Redis for integration tests (requires Docker).
 * <p>
 * <b>One Postgres and one Redis for the whole test run.</b> The containers are started once, when this
 * class is loaded, and shared by every Spring test context. They are deliberately not Spring beans:
 * a bean container would be started again for each context and stopped when that context closes.
 * Testcontainers removes them when the JVM exits. Tests must not assume an empty database: each one
 * creates its own uniquely-named tenants.
 * <p>
 * Postgres is set up exactly like docker-compose: the same {@code docker/postgres/init.sql} creates the
 * {@code tenantdesk_app} role. Flyway migrates as the container's owner/superuser, but the application
 * connects as {@code tenantdesk_app}. Superusers silently bypass row-level security, so testing as one
 * would make every isolation test pass for the wrong reason.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    public static final String APP_ROLE = "tenantdesk_app";

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                    .withDatabaseName("tenantdesk")
                    .withCopyFileToContainer(
                            MountableFile.forHostPath("docker/postgres/init.sql"),
                            "/docker-entrypoint-initdb.d/01-init.sql");

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @Bean
    DynamicPropertyRegistrar containerProperties() {
        return registry -> {
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", () -> APP_ROLE);
            registry.add("spring.datasource.password", () -> APP_ROLE);
            registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
            registry.add("spring.flyway.user", POSTGRES::getUsername);
            registry.add("spring.flyway.password", POSTGRES::getPassword);
            registry.add("spring.data.redis.host", REDIS::getHost);
            registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        };
    }
}
