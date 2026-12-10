package io.github.priyanarora.qeue.registrationservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class HealthIntegrationTests extends RegistrationIntegrationTest {
    @Autowired
    private HealthEndpointGroups healthGroups;

    @Test
    void exposesActuatorProbes() throws Exception {
        assertThat(mvc.perform(get("/actuator/health/liveness")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("UP"));
        assertThat(mvc.perform(get("/actuator/health/readiness")))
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
