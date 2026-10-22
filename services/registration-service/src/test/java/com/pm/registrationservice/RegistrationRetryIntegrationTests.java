package com.pm.registrationservice;

import com.pm.registrationservice.config.RegistrationRabbitConfig;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(properties = {
        "qeue.ticket.secret=test-ticket-secret-with-at-least-32-bytes",
        "spring.rabbitmq.listener.simple.auto-startup=true"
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
    private EventInventoryRepository inventoryRepository;

    @Test
    void listenerRetriesFailedProjectionInsteadOfDeadLettering() throws Exception {
        UUID eventId = UUID.randomUUID();
        String payload = objectMapper.writeValueAsString(Map.ofEntries(
                Map.entry("eventType", "EventPublished"),
                Map.entry("eventId", eventId),
                Map.entry("organizerId", UUID.randomUUID()),
                Map.entry("title", "Retry Lab"),
                Map.entry("startsAt", Instant.now().plusSeconds(86400)),
                Map.entry("venueName", "Test Hall"),
                Map.entry("timezone", "UTC"),
                Map.entry("capacity", 10),
                Map.entry("status", "PUBLISHED"),
                Map.entry("registrationTypes", List.of()),
                Map.entry("registrationQuestions", List.of())
        ));
        doThrow(new IllegalStateException("transient failure")).doCallRealMethod()
                .when(objectMapper).readValue(eq(payload), eq(EventInventoryMessage.class));

        rabbitTemplate.convertAndSend(RegistrationRabbitConfig.EXCHANGE, RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, payload);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(inventoryRepository.findById(eventId)).isPresent());
        assertThat(rabbitTemplate.receive(RegistrationRabbitConfig.INVENTORY_DEAD_LETTER_QUEUE)).isNull();
    }
}
