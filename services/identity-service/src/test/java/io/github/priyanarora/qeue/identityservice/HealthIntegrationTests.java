package io.github.priyanarora.qeue.identityservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class HealthIntegrationTests extends IdentityIntegrationTest {
    @Autowired
    private HealthEndpointGroups healthGroups;

    @Test
    void readinessChecksDatabaseAndBrokerButLivenessChecksNeither() {
        assertThat(healthGroups.get("readiness").isMember("db")).isTrue();
        assertThat(healthGroups.get("readiness").isMember("rabbit")).isTrue();
        assertThat(healthGroups.get("liveness").isMember("db")).isFalse();
        assertThat(healthGroups.get("liveness").isMember("rabbit")).isFalse();
    }

    @Test
    void prometheusEndpointExposesHttpMetrics_OBS1() {
        assertThat(mvc.get().uri("/api/auth/me")).hasStatus(401);

        assertThat(mvc.get().uri("/actuator/prometheus"))
                .hasStatusOk()
                .bodyText()
                .contains("http_server_requests_seconds_count{")
                .contains("outbox_oldest_pending_age_seconds")
                .contains("uri=\"/api/auth/me\"");
    }

    @Test
    void actuatorReportsLiveness() throws Exception {
        assertThat(mvc.perform(get("/actuator/health/liveness")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("UP"));
    }
}
