package io.github.priyanarora.qeue.registrationservice.inventory;

import io.github.priyanarora.qeue.registrationservice.RabbitTestcontainersConfiguration;
import io.github.priyanarora.qeue.registrationservice.TestcontainersConfiguration;
import io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=true")
@Import({TestcontainersConfiguration.class, RabbitTestcontainersConfiguration.class})
class EventInventoryRetryIntegrationTests {
    @MockitoSpyBean
    private ObjectMapper objectMapper;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @MockitoSpyBean
    private InventoryProjectionService projection;

    @Autowired
    private EventInventoryConsumer consumer;

    @Autowired
    private EventInventoryRepository inventoryRepository;

    @Test
    void eventCancelledForUnknownEventIsRetried_CXL12() throws Exception {
        UUID eventId = UUID.randomUUID();
        String cancelled = objectMapper.writeValueAsString(Map.of("eventType", "EventCancelled", "eventId", eventId));

        rabbitTemplate.convertAndSend(RegistrationRabbitConfig.EXCHANGE,
                RegistrationRabbitConfig.EVENT_CANCELLED_ROUTING_KEY, cancelled);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                verify(projection, atLeast(2)).handleCancelled(any()));
        assertThat(inventoryRepository.findById(eventId)).as("a cancel never creates a row").isEmpty();

        // The late EventPublished lands while the cancel is still being retried
        consumer.consumeEventMessage(objectMapper.writeValueAsString(Map.ofEntries(
                Map.entry("eventType", "EventPublished"),
                Map.entry("eventId", eventId),
                Map.entry("organizerId", UUID.randomUUID()),
                Map.entry("title", "Overtaken Lab"),
                Map.entry("startsAt", Instant.now().plusSeconds(86400)),
                Map.entry("venueName", "Test Hall"),
                Map.entry("timezone", "UTC"),
                Map.entry("capacity", 10),
                Map.entry("registrationTypes", List.of()),
                Map.entry("registrationQuestions", List.of())
        )), null);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(inventoryRepository.findById(eventId)).get()
                        .extracting(EventInventory::getEventStatus).isEqualTo(EventStatus.CANCELLED));
        assertThat(rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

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
                Map.entry("registrationTypes", List.of()),
                Map.entry("registrationQuestions", List.of())
        ));
        doThrow(new IllegalStateException("transient failure")).doCallRealMethod()
                .when(objectMapper).readValue(eq(payload), eq(EventInventoryMessage.class));

        rabbitTemplate.convertAndSend(RegistrationRabbitConfig.EXCHANGE,
                RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, payload);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(inventoryRepository.findById(eventId)).isPresent());
        assertThat(rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

    @Test
    void unreadableMessageGoesStraightToDeadLetterQueueWithoutRetries() throws Exception {
        String payload = "{not json";

        rabbitTemplate.convertAndSend(RegistrationRabbitConfig.EXCHANGE,
                RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, payload);

        // Five attempts at the production backoff take 15 s, so a dead letter inside 10 s means there was no retry.
        Message deadLettered = rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE, 10_000);
        assertThat(deadLettered).isNotNull();
        verify(objectMapper, times(1)).readValue(eq(payload), eq(EventInventoryMessage.class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "EventUpdated")
    void messageWithoutKnownEventTypeIsParkedWithoutRetry_OUT13(String eventType) throws Exception {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> message = new HashMap<>(Map.ofEntries(
                Map.entry("eventId", eventId),
                Map.entry("organizerId", UUID.randomUUID()),
                Map.entry("title", "No Type Lab"),
                Map.entry("startsAt", Instant.now().plusSeconds(86400)),
                Map.entry("venueName", "Test Hall"),
                Map.entry("timezone", "UTC"),
                Map.entry("capacity", 10),
                Map.entry("registrationTypes", List.of()),
                Map.entry("registrationQuestions", List.of())
        ));

        Optional.ofNullable(eventType).ifPresent(type -> message.put("eventType", type));
        String payload = objectMapper.writeValueAsString(message);

        rabbitTemplate.convertAndSend(RegistrationRabbitConfig.EXCHANGE,
                RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, payload);

        // Five attempts at the production backoff take 15 s, so a dead letter inside 10 s means there was no retry.
        Message deadLettered = rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE, 10_000);
        assertThat(deadLettered).isNotNull();
        assertThat(new String(deadLettered.getBody(), StandardCharsets.UTF_8)).isEqualTo(payload);
        verify(objectMapper, times(1)).readValue(eq(payload), eq(EventInventoryMessage.class));
        assertThat(inventoryRepository.findById(eventId)).isEmpty();
    }

    @Test
    void nullBodyIsParkedWithoutRetry_OUT13() throws Exception {
        String payload = "null";

        rabbitTemplate.convertAndSend(RegistrationRabbitConfig.EXCHANGE,
                RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, payload);

        // Five attempts at the production backoff take 15 s, so a dead letter inside 10 s means there was no retry.
        Message deadLettered = rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE, 10_000);
        assertThat(deadLettered).isNotNull();
        assertThat(new String(deadLettered.getBody(), StandardCharsets.UTF_8)).isEqualTo(payload);
        verify(objectMapper, times(1)).readValue(eq(payload), eq(EventInventoryMessage.class));
    }
}
