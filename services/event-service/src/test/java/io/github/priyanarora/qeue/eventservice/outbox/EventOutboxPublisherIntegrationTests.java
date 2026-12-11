package io.github.priyanarora.qeue.eventservice.outbox;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;
import io.github.priyanarora.qeue.eventservice.web.RequestIdFilter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.net.ConnectException;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static io.github.priyanarora.qeue.eventservice.config.EventRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY;
import static io.github.priyanarora.qeue.eventservice.config.EventRabbitConfig.EXCHANGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class EventOutboxPublisherIntegrationTests extends EventIntegrationTest {
    /** How the mocked broker answers one send. */
    enum BrokerReply {
        ACK {
            @Override
            void answer(InvocationOnMock send) {
                confirm(send, new CorrelationData.Confirm(true, null));
            }
        },
        NACK {
            @Override
            void answer(InvocationOnMock send) {
                confirm(send, new CorrelationData.Confirm(false, "nack"));
            }
        },
        RETURNED {
            @Override
            void answer(InvocationOnMock send) {
                CorrelationData correlation = send.getArgument(4);
                correlation.setReturned(new ReturnedMessage(
                        new Message(new byte[0], new MessageProperties()),
                        312,
                        "NO_ROUTE",
                        send.getArgument(0),
                        send.getArgument(1)));
                confirm(send, new CorrelationData.Confirm(true, null));
            }
        },
        THROWS {
            @Override
            void answer(InvocationOnMock send) {
                throw new AmqpConnectException(new ConnectException("broker down"));
            }
        };

        abstract void answer(InvocationOnMock send);

        private static void confirm(InvocationOnMock send, CorrelationData.Confirm confirm) {
            CorrelationData correlation = send.getArgument(4);
            correlation.getFuture().complete(confirm);
        }
    }

    // Each test starts from an empty outbox, so the rows it writes are the only ones sent.
    @BeforeEach
    void emptyOutbox() {
        jdbcTemplate.update("TRUNCATE event_outbox_messages");
    }

    @Test
    void publisherSendsPendingOutboxMessageAndMarksItPublished() throws Exception {
        String title = "Rabbit Publish Flow " + UUID.randomUUID();
        String response = assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(title, 30))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        UUID eventId = UUID.fromString(objectMapper.readTree(response).get("id").asText());

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk();

        brokerReplies(BrokerReply.ACK);
        outboxPublisher.publishPending();

        assertThat(rowStatus(eventId, "EventPublished")).isEqualTo(OutboxStatus.PUBLISHED);
        verify(rabbitTemplate).convertAndSend(eq(EXCHANGE), eq(EVENT_PUBLISHED_ROUTING_KEY),
                eq(outboxMessage(eventId, "EventPublished").orElseThrow().getPayloadJson()),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @ParameterizedTest
    @EnumSource(value = BrokerReply.class, names = {"NACK", "RETURNED", "THROWS"})
    void unconfirmedRowStaysPendingAndHoldsBackLaterRowsUntilTheNextRun(BrokerReply reply) throws Exception {
        UUID unconfirmed = createDraftEvent("Unconfirmed " + UUID.randomUUID(), 30).id();
        UUID later = createDraftEvent("Later " + UUID.randomUUID(), 30).id();
        publish(unconfirmed);
        publish(later);

        brokerReplies(reply);
        outboxPublisher.publishPending();

        EventOutboxMessage row = outboxMessage(unconfirmed, "EventPublished").orElseThrow();
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.getPublishedAt()).isNull();
        assertThat(row.getRoutingKey()).isEqualTo(EVENT_PUBLISHED_ROUTING_KEY);
        assertThat(rowStatus(later, "EventPublished"))
                .as("later row must not overtake")
                .isEqualTo(OutboxStatus.PENDING);

        outboxPublisher.publishPending();

        assertThat(rowStatus(unconfirmed, "EventPublished")).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(rowStatus(later, "EventPublished")).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void publisherSendsRowsInInsertOrderEvenWhenCreatedAtDisagrees() {
        brokerReplies(BrokerReply.ACK);
        outboxRepository.saveAndFlush(outboxRow("first"));
        EventOutboxMessage second = outboxRepository.saveAndFlush(outboxRow("second"));
        jdbcTemplate.update(
                "UPDATE event_outbox_messages SET created_at = created_at - interval '1 minute' WHERE id = ?",
                second.getId());

        outboxPublisher.publishPending();

        ArgumentCaptor<Object> payloads = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, times(2)).convertAndSend(anyString(), anyString(), payloads.capture(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        assertThat(payloads.getAllValues()).containsExactly("first", "second");
    }

    @Test
    void publisherDrainsABacklogLargerThanOneBatchInOneRun() {
        brokerReplies(BrokerReply.ACK);
        List<EventOutboxMessage> backlog = IntStream.range(0, 101).mapToObj(i -> outboxRow("{}")).toList();
        outboxRepository.saveAll(backlog);

        assertThat(outboxPublisher.publishPending()).isEqualTo(101);

        assertThat(outboxRepository.findAllById(backlog.stream().map(EventOutboxMessage::getId).toList()))
                .extracting(EventOutboxMessage::getStatus).containsOnly(OutboxStatus.PUBLISHED);
    }

    @Test
    void requestIdFromTheGatewayReachesTheOutboxRowAndTheMessageHeader() throws Exception {
        UUID eventId = createDraftEvent("Traced " + UUID.randomUUID(), 30).id();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders())
                        .header(RequestIdFilter.HEADER, "req-123")))
                .hasStatusOk();

        EventOutboxMessage row = outboxMessage(eventId, "EventPublished").orElseThrow();
        assertThat(row.getRequestId()).isEqualTo("req-123");
        brokerReplies(BrokerReply.ACK);
        outboxPublisher.publishPending();
        ArgumentCaptor<MessagePostProcessor> sent = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate).convertAndSend(eq(EXCHANGE), eq(EVENT_PUBLISHED_ROUTING_KEY), eq(row.getPayloadJson()),
                sent.capture(), any(CorrelationData.class));
        Message message = sent.getValue().postProcessMessage(new Message(new byte[0], new MessageProperties()));
        assertThat(message.getMessageProperties().getHeaders()).containsEntry(RequestIdFilter.HEADER, "req-123");
    }

    /** The next send gets {@code first} and every later send is acked. */
    private void brokerReplies(BrokerReply first) {
        doAnswer(reply(first)).doAnswer(reply(BrokerReply.ACK))
                .when(rabbitTemplate)
                .convertAndSend(anyString(), anyString(), any(Object.class), any(MessagePostProcessor.class),
                        any(CorrelationData.class));
    }

    private static Answer<Void> reply(BrokerReply reply) {
        return send -> {
            reply.answer(send);
            return null;
        };
    }
}
