package org.example.tenatdesk.observability;

import org.example.tenatdesk.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatusCode;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Kubernetes setup: actuator on its own port (the chart sets MANAGEMENT_SERVER_PORT=8081, which the
 * Service/Ingress don't expose). Real HTTP on two ports, so this also checks that the security rules apply
 * to the management server.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ManagementPortTest {

    @LocalServerPort
    int apiPort;
    @LocalManagementPort
    int managementPort;

    @Test
    void prometheusIsScrapableWithoutTokenOnTheManagementPort() {
        var response = get(managementPort, "/actuator/prometheus");
        assertThat(response.status().value()).isEqualTo(200);
        assertThat(response.body()).contains("jvm_memory_used_bytes");
    }

    @Test
    void otherActuatorEndpointsStillNeedPlatformAdmin() {
        assertThat(get(managementPort, "/actuator/metrics").status().value()).isEqualTo(401);
        assertThat(get(managementPort, "/actuator/health/readiness").status().value()).isEqualTo(200);
    }

    @Test
    void actuatorIsNotReachableThroughTheApiPort() {
        assertThat(get(apiPort, "/actuator/prometheus").status().value()).isIn(401, 404);
        // the load balancer health check uses the API port
        assertThat(get(apiPort, "/readyz").status().value()).isEqualTo(200);
    }

    private record Response(HttpStatusCode status, String body) {
    }

    private static Response get(int port, String path) {
        return RestClient.create().get().uri("http://localhost:" + port + path)
                .exchange((request, response) -> new Response(response.getStatusCode(),
                        new String(response.getBody().readAllBytes())));
    }
}
