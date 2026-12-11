package io.github.priyanarora.qeue.registrationservice.outbox;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.web.RequestIdFilter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.net.ConnectException;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig.EXCHANGE;
import static io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class RegistrationOutboxPublisherIntegrationTests extends RegistrationIntegrationTest {
    private static final CorrelationData.Confirm ACK = new CorrelationData.Confirm(true, null);
    private static final CorrelationData.Confirm NACK = new CorrelationData.Confirm(false, "nack");

    // Each test starts from an empty outbox, so the rows it writes are the only ones sent.
    @BeforeEach
    void emptyOutbox() {
        jdbcTemplate.update("TRUNCATE registration_outbox_messages");
    }

    @Test
    void publisherSendsRegistrationConfirmedMessageAndMarksItPublished() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));

        UUID registrationId = registerAndReadId(eventId, attendeeId, "rabbit-confirmed@example.com",
                "rabbit-confirmed");
        brokerAcks();

        outboxPublisher.publishPending();

        assertThat(confirmedRowStatus(registrationId)).isEqualTo(OutboxStatus.PUBLISHED);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq(EXCHANGE),
                eq(REGISTRATION_CONFIRMED_ROUTING_KEY),
                anyString(),
                any(MessagePostProcessor.class),
                any(CorrelationData.class)
        );
    }

    static Stream<Arguments> failedSends() {
        Answer<Void> brokerDown = send -> {
            throw new AmqpConnectException(new ConnectException("broker down"));
        };
        return Stream.of(
                Arguments.of("nack", confirm(NACK)),
                Arguments.of("broker down", brokerDown));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failedSends")
    void unconfirmedRowStaysPendingAndHoldsBackLaterRowsUntilTheNextRun(String failure,
            Answer<Void> firstReply) throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));
        UUID unconfirmed = registerAndReadId(eventId, UUID.randomUUID(), "rabbit-unconfirmed@example.com",
                "rabbit-unconfirmed");
        UUID later = registerAndReadId(eventId, UUID.randomUUID(), "rabbit-later@example.com", "rabbit-later");
        doAnswer(firstReply)
                .doAnswer(confirm(ACK))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                        any(MessagePostProcessor.class), any(CorrelationData.class));

        outboxPublisher.publishPending();

        RegistrationOutboxMessage row = outboxMessage(unconfirmed, "RegistrationConfirmed").orElseThrow();
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.getPublishedAt()).isNull();
        assertThat(confirmedRowStatus(later)).as("later row must not overtake").isEqualTo(OutboxStatus.PENDING);

        outboxPublisher.publishPending();

        assertThat(confirmedRowStatus(unconfirmed)).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(confirmedRowStatus(later)).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void requestIdFromTheGatewayReachesTheOutboxRowAndTheMessageHeader() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 2, 0, EventStatus.PUBLISHED));

        String response = assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "traced@example.com"))
                        .header(RequestIdFilter.HEADER, "req-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("traced-" + eventId))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();

        UUID registrationId = UUID.fromString(objectMapper.readTree(response).get("registrationId").asText());
        RegistrationOutboxMessage row = outboxMessage(registrationId, "RegistrationConfirmed").orElseThrow();
        assertThat(row.getRequestId()).isEqualTo("req-123");
        brokerAcks();
        outboxPublisher.publishPending();
        ArgumentCaptor<MessagePostProcessor> sent = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate).convertAndSend(eq(EXCHANGE), eq(REGISTRATION_CONFIRMED_ROUTING_KEY),
                eq(row.getPayloadJson()),
                sent.capture(), any(CorrelationData.class));
        Message message = sent.getValue().postProcessMessage(new Message(new byte[0], new MessageProperties()));
        assertThat(message.getMessageProperties().getHeaders()).containsEntry(RequestIdFilter.HEADER, "req-123");
    }

    @Test
    void publisherSendsRowsInInsertOrderEvenWhenCreatedAtDisagrees() {
        brokerAcks();
        outboxRepository.saveAndFlush(outboxRow("first"));
        RegistrationOutboxMessage second = outboxRepository.saveAndFlush(outboxRow("second"));
        jdbcTemplate.update(
                "UPDATE registration_outbox_messages SET created_at = created_at - interval '1 minute' WHERE id = ?",
                second.getId());

        outboxPublisher.publishPending();

        ArgumentCaptor<Object> payloads = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, times(2)).convertAndSend(anyString(), anyString(), payloads.capture(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        assertThat(payloads.getAllValues()).containsExactly("first", "second");
    }

    @Test
    void publisherDrainsABacklogLargerThanOneBatchInOneRun() {
        brokerAcks();
        List<RegistrationOutboxMessage> backlog = IntStream.range(0, 101)
                .mapToObj(i -> outboxRow("row-" + i))
                .toList();
        outboxRepository.saveAll(backlog);

        assertThat(outboxPublisher.publishPending()).isEqualTo(101);

        assertThat(outboxRepository.findAllById(backlog.stream().map(RegistrationOutboxMessage::getId).toList()))
                .extracting(RegistrationOutboxMessage::getStatus).containsOnly(OutboxStatus.PUBLISHED);
    }

    private void brokerAcks() {
        doAnswer(confirm(ACK))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                        any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    private static Answer<Void> confirm(CorrelationData.Confirm reply) {
        return invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().complete(reply);
            return null;
        };
    }

    private RegistrationOutboxMessage outboxRow(String payload) {
        RegistrationOutboxMessage row = new RegistrationOutboxMessage();
        row.setAggregateId(UUID.randomUUID());
        row.setEventType("RegistrationConfirmed");
        row.setRoutingKey(REGISTRATION_CONFIRMED_ROUTING_KEY);
        row.setPayloadJson(payload);
        row.setStatus(OutboxStatus.PENDING);
        return row;
    }

    private OutboxStatus confirmedRowStatus(UUID registrationId) {
        return outboxMessage(registrationId, "RegistrationConfirmed").orElseThrow().getStatus();
    }
}
