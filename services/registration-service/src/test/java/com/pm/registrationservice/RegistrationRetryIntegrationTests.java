package com.pm.registrationservice;

import com.pm.registrationservice.config.RegistrationRabbitProperties;
import com.pm.registrationservice.messaging.EventInventoryMessage;
import com.pm.registrationservice.repository.EventInventoryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(properties = {
        "qeue.ticket.secret=test-ticket-secret-with-at-least-32-bytes",
        "qeue.rabbitmq.listener-enabled=true"
})
@Import({TestcontainersConfiguration.class, RegistrationRetryIntegrationTests.RabbitConfiguration.class})
class RegistrationRetryIntegrationTests {

    @TestConfiguration(proxyBeanMethods = false)
    static class RabbitConfiguration {
        @Bean
        @ServiceConnection
        RabbitMQContainer rabbit() {
            return new RabbitMQContainer("rabbitmq:3.13-management-alpine");
        }
    }

    @MockitoSpyBean
    private ObjectMapper objectMapper;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RegistrationRabbitProperties rabbitProperties;

    @Autowired
    private EventInventoryRepository inventoryRepository;

    @Test
    void listenerRetriesFailedProjectionInsteadOfDeadLettering() throws Exception {
        UUID eventId = UUID.randomUUID();
        String payload = objectMapper.writeValueAsString(Map.of(
                "eventType", "EventPublished",
                "eventId", eventId,
                "organizerId", UUID.randomUUID(),
                "title", "Retry Lab",
                "startsAt", Instant.now().plusSeconds(86400),
                "venueName", "Test Hall",
                "timezone", "UTC",
                "capacity", 10,
                "status", "PUBLISHED"
        ));
        doThrow(new IllegalStateException("transient failure")).doCallRealMethod()
                .when(objectMapper).readValue(eq(payload), eq(EventInventoryMessage.class));

        rabbitTemplate.convertAndSend(rabbitProperties.getExchange(), rabbitProperties.getEventPublishedRoutingKey(), payload);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(inventoryRepository.findById(eventId)).isPresent());
        assertThat(rabbitTemplate.receive(rabbitProperties.getInventoryDeadLetterQueue())).isNull();
    }
}
