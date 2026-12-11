package io.github.priyanarora.qeue.registrationservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class HealthIntegrationTests extends RegistrationIntegrationTest {
    @Autowired
    private HealthEndpointGroups healthGroups;

    @Test
    void prometheusEndpointExposesHttpMetrics_OBS1() {
        String eventId = UUID.randomUUID().toString();

        assertThat(mvc.get().uri("/api/events/{eventId}/availability", eventId)).hasStatus(404);

        assertThat(mvc.get().uri("/actuator/prometheus"))
                .hasStatusOk()
                .bodyText()
                .contains("outbox_oldest_pending_age_seconds")
                .contains("uri=\"/api/events/{eventId}/availability\"")
                .doesNotContain(eventId);
    }

    @Test
    void exposesLivenessProbe() throws Exception {
        assertThat(mvc.perform(get("/actuator/health/liveness")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("UP"));
    }

    @Test
    void readinessChecksDatabaseAndBrokerButLivenessChecksNeither() {
        assertThat(healthGroups.get("readiness").isMember("db")).isTrue();
        assertThat(healthGroups.get("readiness").isMember("rabbit")).isTrue();
        assertThat(healthGroups.get("liveness").isMember("db")).isFalse();
        assertThat(healthGroups.get("liveness").isMember("rabbit")).isFalse();
    }
}
