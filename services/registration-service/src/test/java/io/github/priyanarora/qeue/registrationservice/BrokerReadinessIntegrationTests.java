package io.github.priyanarora.qeue.registrationservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.rabbitmq.RabbitMQContainer;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Readiness against a broker this class owns, so stopping it leaves the shared broker running. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, BrokerReadinessIntegrationTests.OwnBroker.class})
@DirtiesContext
class BrokerReadinessIntegrationTests {
    private static final String READINESS = "/actuator/health/readiness";
    private static final String LIVENESS = "/actuator/health/liveness";
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.4-management-alpine");

    @TestConfiguration(proxyBeanMethods = false)
    static class OwnBroker {
        @Bean
        @ServiceConnection
        RabbitMQContainer rabbit() {
            return RABBIT;
        }
    }

    @Autowired
    private MockMvcTester mvc;

    @Test
    void readinessGoesDownWhenTheBrokerStops_AUTH16() {
        assertThat(mvc.get().uri(READINESS)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("UP");

        RABBIT.stop();

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(mvc.get().uri(READINESS)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                        .bodyJson().extractingPath("$.status").isEqualTo("DOWN"));
        assertThat(mvc.get().uri(LIVENESS)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("UP");
    }
}
