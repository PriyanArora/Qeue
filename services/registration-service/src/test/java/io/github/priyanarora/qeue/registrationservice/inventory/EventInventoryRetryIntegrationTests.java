package io.github.priyanarora.qeue.registrationservice.inventory;

import io.github.priyanarora.qeue.registrationservice.RabbitTestcontainersConfiguration;
import io.github.priyanarora.qeue.registrationservice.TestcontainersConfiguration;
import io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxMessage;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxRepository;
import io.github.priyanarora.qeue.registrationservice.registration.Attendee;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRequestDTO;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationService;
import io.github.priyanarora.qeue.registrationservice.web.RequestIdFilter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitProperties;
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
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=true")
@Import({TestcontainersConfiguration.class, RabbitTestcontainersConfiguration.class})
class EventInventoryRetryIntegrationTests {
    // The test config sets the delays to 100ms, 200ms and 400ms
    private static final List<String> DELAY_QUEUES = List.of(
            RegistrationRabbitConfig.INVENTORY_QUEUE + ".retry.100",
            RegistrationRabbitConfig.INVENTORY_QUEUE + ".retry.200",
            RegistrationRabbitConfig.INVENTORY_QUEUE + ".retry.400");
    private static final int ATTEMPTS = 1 + DELAY_QUEUES.size();
    private static final long PARK_TIMEOUT_MILLIS = 10_000;
    // Longer than every delay together, so a retry still on its way would have arrived
    private static final long NO_COPY_TIMEOUT_MILLIS = 1_500;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitListenerEndpointRegistry listenerRegistry;

    @Autowired
    private RabbitProperties rabbitProperties;

    @MockitoSpyBean
    private InventoryProjectionService projection;

    @Autowired
    private EventInventoryConsumer consumer;

    @Autowired
    private EventInventoryRepository inventoryRepository;

    @Autowired
    private RegistrationService registrationService;

    @Autowired
    private RegistrationOutboxRepository outboxRepository;

    @BeforeEach
    void emptyDeadLetterQueue() {
        amqpAdmin.purgeQueue(RegistrationRabbitConfig.DEAD_LETTER_QUEUE, false);
    }

    @Test
    void transientFailureRetriesThenParks_OUT10() {
        UUID eventId = UUID.randomUUID();
        doThrow(new IllegalStateException("database down"))
                .when(projection).handlePublished(argThat(message -> eventId.equals(message.eventId())));

        publish(RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, publishedPayload(eventId, "Outage Lab"));

        Message parked = rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE, PARK_TIMEOUT_MILLIS);
        assertThat(parked).isNotNull();
        verify(projection, times(ATTEMPTS)).handlePublished(argThat(message -> eventId.equals(message.eventId())));
        assertThat(deathQueues(parked)).containsExactly(RegistrationRabbitConfig.INVENTORY_QUEUE,
                DELAY_QUEUES.getLast());
        assertThat(inventoryRepository.findById(eventId)).isEmpty();
    }

    @Test
    void retryReturnsOnlyToTheFailingQueue_OUT10() {
        UUID eventId = UUID.randomUUID();
        // Durable and not auto-delete, because each timed receive cancels its consumer
        Queue bystander = new Queue("registration-test.bystander." + eventId, true, false, false);
        amqpAdmin.declareQueue(bystander);
        Binding bystanderBinding = new Binding(bystander.getName(), Binding.DestinationType.QUEUE,
                RegistrationRabbitConfig.EXCHANGE, RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, null);
        amqpAdmin.declareBinding(bystanderBinding);
        doThrow(new IllegalStateException("database down")).doCallRealMethod()
                .when(projection).handlePublished(argThat(message -> eventId.equals(message.eventId())));

        try {
            publish(RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, publishedPayload(eventId, "Bystander Lab"));

            await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                    assertThat(inventoryRepository.findById(eventId)).isPresent());
            assertThat(rabbitTemplate.receive(bystander.getName(), PARK_TIMEOUT_MILLIS)).isNotNull();
            assertThat(rabbitTemplate.receive(bystander.getName(), NO_COPY_TIMEOUT_MILLIS)).isNull();
        } finally {
            amqpAdmin.deleteQueue(bystander.getName());
        }
    }

    @Test
    void surveyPublishedForUnknownEventIsRetried_OUT10() {
        UUID eventId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        String survey = json(Map.of("eventType", "SurveyPublished", "eventId", eventId, "surveyId", surveyId,
                "questions", List.of()));

        publish(RegistrationRabbitConfig.SURVEY_PUBLISHED_ROUTING_KEY, survey);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                verify(projection, atLeast(2)).handleSurveyPublished(argThat(message ->
                        eventId.equals(message.eventId()))));

        // The late EventPublished lands while the survey is still being retried
        consumer.consumeEventMessage(publishedPayload(eventId, "Late Survey Lab"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(inventoryRepository.findById(eventId)).get()
                        .extracting(EventInventory::getActiveSurveyId).isEqualTo(surveyId));
        assertThat(rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

    @Test
    void eventCancelledForUnknownEventIsRetried_CXL12() {
        UUID eventId = UUID.randomUUID();
        String cancelled = json(Map.of("eventType", "EventCancelled", "eventId", eventId));

        publish(RegistrationRabbitConfig.EVENT_CANCELLED_ROUTING_KEY, cancelled);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                verify(projection, atLeast(2)).handleCancelled(argThat(message -> eventId.equals(message.eventId()))));
        assertThat(inventoryRepository.findById(eventId)).as("a cancel never creates a row").isEmpty();

        // The late EventPublished lands while the cancel is still being retried
        consumer.consumeEventMessage(publishedPayload(eventId, "Overtaken Lab"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(inventoryRepository.findById(eventId)).get()
                        .extracting(EventInventory::getEventStatus).isEqualTo(EventStatus.CANCELLED));
        assertThat(rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

    @Test
    void listenerRetriesFailedProjectionInsteadOfDeadLettering() {
        UUID eventId = UUID.randomUUID();
        doThrow(new IllegalStateException("transient failure")).doCallRealMethod()
                .when(projection).handlePublished(argThat(message -> eventId.equals(message.eventId())));

        publish(RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, publishedPayload(eventId, "Retry Lab"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(inventoryRepository.findById(eventId)).isPresent());
        assertThat(rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

    @Test
    void unreadableMessageGoesStraightToDeadLetterQueueWithoutRetries() {
        String payload = "{not json";

        publish(RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, payload);

        assertParkedOnFirstFailure(payload);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "EventUpdated")
    void messageWithoutKnownEventTypeIsParkedWithoutRetry_OUT13(String eventType) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> message = new HashMap<>(publishedFields(eventId, "No Type Lab"));
        message.remove("eventType");
        Optional.ofNullable(eventType).ifPresent(type -> message.put("eventType", type));
        String payload = json(message);

        publish(RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, payload);

        assertParkedOnFirstFailure(payload);
        assertThat(inventoryRepository.findById(eventId)).isEmpty();
    }

    @Test
    void nullBodyIsParkedWithoutRetry_OUT13() {
        String payload = "null";

        publish(RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, payload);

        assertParkedOnFirstFailure(payload);
    }

    @Test
    void requestIdOnAnInboundMessageTagsTheOutboxRowsItCausesAndIsClearedAfterwards() {
        String requestId = "req-" + UUID.randomUUID();
        UUID taggedEvent = UUID.randomUUID();
        UUID untaggedEvent = UUID.randomUUID();
        UUID taggedRegistration = publishAndRegister(taggedEvent);
        UUID untaggedRegistration = publishAndRegister(untaggedEvent);

        publish(RegistrationRabbitConfig.EVENT_CANCELLED_ROUTING_KEY, cancelledPayload(taggedEvent), requestId);
        publish(RegistrationRabbitConfig.EVENT_CANCELLED_ROUTING_KEY, cancelledPayload(untaggedEvent));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(cancelledRow(untaggedRegistration)).isPresent());
        assertThat(cancelledRow(taggedRegistration)).get()
                .extracting(RegistrationOutboxMessage::getRequestId).isEqualTo(requestId);
        assertThat(cancelledRow(untaggedRegistration)).get()
                .extracting(RegistrationOutboxMessage::getRequestId).isNull();
    }

    @Test
    void listenerRunsOneConsumer_OUT18() {
        assertThat(listenerRegistry.getListenerContainers()).singleElement()
                .isInstanceOfSatisfying(SimpleMessageListenerContainer.class, container ->
                        assertThat(container.getActiveConsumerCount()).isEqualTo(1));
        assertThat(rabbitProperties.getListener().getSimple().getConcurrency()).isEqualTo(1);
        assertThat(rabbitProperties.getListener().getSimple().getMaxConcurrency()).isEqualTo(1);
    }

    // One rejected death on the consumer queue and none on a delay queue means the first failure parked it
    private void assertParkedOnFirstFailure(String payload) {
        Message parked = rabbitTemplate.receive(RegistrationRabbitConfig.DEAD_LETTER_QUEUE, PARK_TIMEOUT_MILLIS);
        assertThat(parked).isNotNull();
        assertThat(new String(parked.getBody(), StandardCharsets.UTF_8)).isEqualTo(payload);
        assertThat(parked.getMessageProperties().getXDeathHeader()).singleElement()
                .satisfies(death -> assertThat(List.of(death.get("queue"), death.get("reason")))
                        .containsExactly(RegistrationRabbitConfig.INVENTORY_QUEUE, "rejected"));
        verifyNoInteractions(projection);
    }

    private static List<Object> deathQueues(Message message) {
        return message.getMessageProperties().getXDeathHeader().stream()
                .<Object>map(death -> death.get("queue"))
                .toList();
    }

    private void publish(String routingKey, String payload) {
        rabbitTemplate.convertAndSend(RegistrationRabbitConfig.EXCHANGE, routingKey, payload);
    }

    private void publish(String routingKey, String payload, String requestId) {
        rabbitTemplate.convertAndSend(RegistrationRabbitConfig.EXCHANGE, routingKey, payload, message -> {
            message.getMessageProperties().setHeader(RequestIdFilter.HEADER, requestId);
            return message;
        });
    }

    private UUID publishAndRegister(UUID eventId) {
        publish(RegistrationRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY, publishedPayload(eventId, "Trace Lab"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(inventoryRepository.findById(eventId)).isPresent());
        String key = "trace-" + eventId;
        return registrationService.register(eventId,
                new Attendee(UUID.randomUUID(), key + "@example.com", "Trace Attendee"),
                new RegistrationRequestDTO(key, null, List.of())).registrationId();
    }

    private String cancelledPayload(UUID eventId) {
        return json(Map.of("eventType", "EventCancelled", "eventId", eventId));
    }

    private Optional<RegistrationOutboxMessage> cancelledRow(UUID registrationId) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getAggregateId().equals(registrationId)
                        && row.getEventType().equals("RegistrationCancelled"))
                .findFirst();
    }

    private String publishedPayload(UUID eventId, String title) {
        return json(publishedFields(eventId, title));
    }

    private static Map<String, Object> publishedFields(UUID eventId, String title) {
        return Map.ofEntries(
                Map.entry("eventType", "EventPublished"),
                Map.entry("eventId", eventId),
                Map.entry("organizerId", UUID.randomUUID()),
                Map.entry("title", title),
                Map.entry("startsAt", Instant.now().plusSeconds(86400)),
                Map.entry("endsAt", Instant.now().plusSeconds(93600)),
                Map.entry("venueName", "Test Hall"),
                Map.entry("timezone", "UTC"),
                Map.entry("capacity", 10),
                Map.entry("registrationTypes", List.of()),
                Map.entry("registrationQuestions", List.of()));
    }

    private String json(Map<String, Object> fields) {
        return objectMapper.writeValueAsString(fields);
    }
}
