package io.github.priyanarora.qeue.eventservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class HealthIntegrationTests extends EventIntegrationTest {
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
    void actuatorReportsReadinessAndLiveness() throws Exception {
        assertThat(mvc.perform(get("/actuator/health/readiness")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("UP"));
        assertThat(mvc.perform(get("/actuator/health/liveness")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("UP"));
    }
}
