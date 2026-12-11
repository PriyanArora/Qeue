package io.github.priyanarora.qeue.registrationservice.outbox;

import io.github.priyanarora.qeue.registrationservice.RabbitTestcontainersConfiguration;
import io.github.priyanarora.qeue.registrationservice.TestcontainersConfiguration;
import io.github.priyanarora.qeue.registrationservice.web.RequestIdFilter;

import org.junit.jupiter.api.BeforeEach;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig.EXCHANGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The publisher against a live broker, so confirms and returns are the broker's own. */
@SpringBootTest
@Import({TestcontainersConfiguration.class, RabbitTestcontainersConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class RegistrationOutboxBrokerIntegrationTests {
    private static final long RECEIVE_TIMEOUT_MS = 5000;
    private static final String REQUEST_ID = "req-broker";
    private static final Instant NOW = Instant.parse("2026-06-01T00:00:00Z");
    private static final Duration RETENTION = Duration.ofDays(7);
    private static final String INSERT_ROW = "INSERT INTO registration_outbox_messages "
            + "(id, aggregate_id, event_type, routing_key, payload_json, status, created_at, published_at) "
            + "VALUES (?, ?, 'Probe', 'test.probe', ?, ?, ?, ?)";

    @TestBean
    private Clock clock;

    @Autowired
    private RegistrationOutboxRepository outboxRepository;

    @Autowired
    private RegistrationOutboxPublisher outboxPublisher;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MeterRegistry meterRegistry;

    static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    // Each test starts from an empty outbox, so the rows it writes are the only ones sent.
    @BeforeEach
    void emptyOutbox() {
        jdbcTemplate.update("TRUNCATE registration_outbox_messages");
    }

    @Test
    void publisherMarksPublishedOnConfirmAndKeepsPendingWhenUnroutable_OUT5() {
        RegistrationOutboxMessage row = outboxRepository.save(pendingRow());

        outboxPublisher.publishPending();

        assertThat(statusOf(row)).as("no queue bound yet").isEqualTo(OutboxStatus.PENDING);

        String queue = bindQueueTo(row.getRoutingKey());
        outboxPublisher.publishPending();

        assertThat(statusOf(row)).isEqualTo(OutboxStatus.PUBLISHED);
        Message received = rabbitTemplate.receive(queue, RECEIVE_TIMEOUT_MS);
        assertThat(received).isNotNull();
        assertThat(new String(received.getBody(), StandardCharsets.UTF_8)).isEqualTo(row.getPayloadJson());
        assertThat(received.getMessageProperties().getMessageId()).isEqualTo(row.getId().toString());
        assertThat(received.getMessageProperties().getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
    }

    @Test
    void unconfirmedRowLogCarriesItsRequestId_OBS2(CapturedOutput output) {
        RegistrationOutboxMessage traced = pendingRow();
        traced.setRequestId(REQUEST_ID);
        outboxRepository.save(traced);

        outboxPublisher.publishPending();

        assertThat(output.getAll().lines().filter(line -> line.contains("action=publish_outbox")))
                .anyMatch(line -> line.contains("\"requestId\":\"" + REQUEST_ID + "\""));
    }

    @Test
    void outboxAgeGaugeReportsOldestPendingRow_OBS4() {
        Gauge age = meterRegistry.get("outbox.oldest.pending.age").gauge();
        assertThat(age.value()).as("no pending row").isZero();

        insertPendingRow(NOW.minusSeconds(90));
        insertPendingRow(NOW.minusSeconds(30));

        assertThat(age.value()).isEqualTo(90);
    }

    @Test
    void publishedMessageCarriesNoEventTypeOrAggregateIdHeader_OUT7() {
        RegistrationOutboxMessage traced = pendingRow();
        traced.setRequestId(REQUEST_ID);
        RegistrationOutboxMessage row = outboxRepository.save(traced);
        String queue = bindQueueTo(row.getRoutingKey());

        outboxPublisher.publishPending();

        Message received = rabbitTemplate.receive(queue, RECEIVE_TIMEOUT_MS);
        assertThat(received).isNotNull();
        assertThat(received.getMessageProperties().getHeaders())
                .containsEntry(RequestIdFilter.HEADER, REQUEST_ID)
                .doesNotContainKeys("eventType", "aggregateId");
    }

    @Test
    void publishedOutboxRowKeepsNoPayload_OUT19() {
        RegistrationOutboxMessage row = outboxRepository.save(pendingRow());
        String queue = bindQueueTo(row.getRoutingKey());

        outboxPublisher.publishPending();

        RegistrationOutboxMessage published = outboxRepository.findById(row.getId()).orElseThrow();
        assertThat(published.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(published.getPayloadJson()).isNull();
        assertThat(published.getPublishedAt()).isEqualTo(NOW);
        Message received = rabbitTemplate.receive(queue, RECEIVE_TIMEOUT_MS);
        assertThat(received).isNotNull();
        assertThat(new String(received.getBody(), StandardCharsets.UTF_8)).isEqualTo(row.getPayloadJson());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "payload_json = NULL",
        "status = 'PUBLISHED'",
        "status = 'PUBLISHED', payload_json = NULL",
        "published_at = now()"
    })
    void databaseRejectsOutboxRowOutsideItsTwoShapes_OUT19(String change) {
        RegistrationOutboxMessage row = outboxRepository.save(pendingRow());
        String update = "UPDATE registration_outbox_messages SET " + change + " WHERE id = ?";

        assertThatThrownBy(() -> jdbcTemplate.update(update, row.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void publishedOutboxRowsOlderThanSevenDaysAreDeleted_OUT19() {
        UUID expired = insertPublishedRow(NOW.minus(RETENTION).minusSeconds(1));
        UUID kept = insertPublishedRow(NOW.minus(RETENTION));

        outboxPublisher.publishPending();

        assertThat(outboxRepository.existsById(expired)).isFalse();
        assertThat(outboxRepository.existsById(kept)).isTrue();
    }

    @Test
    void pendingRowsAreNeverDeletedByRetention_OUT19() {
        UUID pending = insertPendingRow(NOW.minus(Duration.ofDays(30)));

        outboxPublisher.publishPending();

        assertThat(outboxRepository.findById(pending).orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);
    }

    private UUID insertPublishedRow(Instant publishedAt) {
        UUID id = UUID.randomUUID();
        Timestamp time = Timestamp.from(publishedAt);
        jdbcTemplate.update(INSERT_ROW, id, UUID.randomUUID(), null, OutboxStatus.PUBLISHED.name(), time, time);
        return id;
    }

    private UUID insertPendingRow(Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(INSERT_ROW, id, UUID.randomUUID(), "{}", OutboxStatus.PENDING.name(),
                Timestamp.from(createdAt), null);
        return id;
    }

    // A routing key of its own, so no other queue on the shared broker can receive the row.
    private static RegistrationOutboxMessage pendingRow() {
        UUID probe = UUID.randomUUID();
        RegistrationOutboxMessage row = new RegistrationOutboxMessage();
        row.setAggregateId(UUID.randomUUID());
        row.setEventType("Probe");
        row.setRoutingKey("test.probe." + probe);
        row.setPayloadJson("{\"probe\":\"" + probe + "\"}");
        row.setStatus(OutboxStatus.PENDING);
        return row;
    }

    private String bindQueueTo(String routingKey) {
        Queue queue = amqpAdmin.declareQueue();
        amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(EXCHANGE)).with(routingKey));
        return queue.getName();
    }

    private OutboxStatus statusOf(RegistrationOutboxMessage row) {
        return outboxRepository.findById(row.getId()).orElseThrow().getStatus();
    }
}
