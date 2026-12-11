package io.github.priyanarora.qeue.eventservice.outbox;

import io.github.priyanarora.qeue.eventservice.RabbitTestcontainersConfiguration;
import io.github.priyanarora.qeue.eventservice.TestcontainersConfiguration;
import io.github.priyanarora.qeue.eventservice.web.RequestIdFilter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static io.github.priyanarora.qeue.eventservice.config.EventRabbitConfig.EXCHANGE;
import static org.assertj.core.api.Assertions.assertThat;

/** The publisher against a live broker, so confirms and returns are the broker's own. */
@SpringBootTest
@Import({TestcontainersConfiguration.class, RabbitTestcontainersConfiguration.class})
class EventOutboxBrokerIntegrationTests {
    private static final long RECEIVE_TIMEOUT_MS = 5000;
    private static final String REQUEST_ID = "req-broker";

    @Autowired
    private EventOutboxRepository outboxRepository;

    @Autowired
    private EventOutboxPublisher outboxPublisher;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // Each test starts from an empty outbox, so the rows it writes are the only ones sent.
    @BeforeEach
    void emptyOutbox() {
        jdbcTemplate.update("TRUNCATE event_outbox_messages");
    }

    @Test
    void publisherMarksPublishedOnConfirmAndKeepsPendingWhenUnroutable_OUT5() {
        EventOutboxMessage row = outboxRepository.save(pendingRow());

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
    void publishedMessageCarriesNoEventTypeOrAggregateIdHeader_OUT7() {
        EventOutboxMessage traced = pendingRow();
        traced.setRequestId(REQUEST_ID);
        EventOutboxMessage row = outboxRepository.save(traced);
        String queue = bindQueueTo(row.getRoutingKey());

        outboxPublisher.publishPending();

        Message received = rabbitTemplate.receive(queue, RECEIVE_TIMEOUT_MS);
        assertThat(received).isNotNull();
        assertThat(received.getMessageProperties().getHeaders())
                .containsEntry(RequestIdFilter.HEADER, REQUEST_ID)
                .doesNotContainKeys("eventType", "aggregateId");
    }

    // A routing key of its own, so no other queue on the shared broker can receive the row.
    private static EventOutboxMessage pendingRow() {
        UUID probe = UUID.randomUUID();
        EventOutboxMessage row = new EventOutboxMessage();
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

    private OutboxStatus statusOf(EventOutboxMessage row) {
        return outboxRepository.findById(row.getId()).orElseThrow().getStatus();
    }
}
