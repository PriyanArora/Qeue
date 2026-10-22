package com.pm.registrationservice.messaging;

import com.pm.registrationservice.config.RegistrationRabbitConfig;
import com.pm.registrationservice.model.OutboxStatus;
import com.pm.registrationservice.model.RegistrationOutboxMessage;
import com.pm.registrationservice.repository.RegistrationOutboxRepository;
import com.pm.registrationservice.web.RequestIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class RegistrationOutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(RegistrationOutboxPublisher.class);
    private static final long CONFIRM_TIMEOUT_SECONDS = 5;
    // Matches findTop100ByStatusOrderBySeqAsc.
    private static final int BATCH_SIZE = 100;

    private final RegistrationOutboxRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;
    private final boolean publisherEnabled;

    public RegistrationOutboxPublisher(RegistrationOutboxRepository outboxRepository,
                                       RabbitTemplate rabbitTemplate,
                                       @Value("${qeue.rabbitmq.publisher-enabled}") boolean publisherEnabled) {
        this.outboxRepository = outboxRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.publisherEnabled = publisherEnabled;
    }

    @Scheduled(fixedDelay = 5000)
    public void publishPendingIfEnabled() {
        if (publisherEnabled) {
            publishPending();
        }
    }

    // Keeps going while a whole batch went out, so a backlog does not wait 5 s per 100 rows.
    public int publishPending() {
        int total = 0;
        int sent;
        do {
            sent = publishBatch();
            total += sent;
        } while (sent == BATCH_SIZE);
        return total;
    }

    // ponytail: single replica (OUT-8); add FOR UPDATE SKIP LOCKED row claiming before running more.
    private int publishBatch() {
        int publishedCount = 0;
        for (RegistrationOutboxMessage message : outboxRepository.findTop100ByStatusOrderBySeqAsc(OutboxStatus.PENDING)) {
            if (!publishOne(message)) {
                // Leave the rest PENDING and retry next run, so order is kept (OUT-6).
                break;
            }
            publishedCount++;
        }
        return publishedCount;
    }

    private boolean publishOne(RegistrationOutboxMessage message) {
        CorrelationData correlation = new CorrelationData(message.getId().toString());
        String failure;
        try {
            rabbitTemplate.convertAndSend(
                    RegistrationRabbitConfig.EXCHANGE,
                    message.getRoutingKey(),
                    message.getPayloadJson(),
                    rabbitMessage -> {
                        MessageProperties messageProperties = rabbitMessage.getMessageProperties();
                        messageProperties.setMessageId(message.getId().toString());
                        messageProperties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
                        messageProperties.setHeader("eventType", message.getEventType());
                        messageProperties.setHeader("aggregateId", message.getAggregateId().toString());
                        if (message.getRequestId() != null) {
                            messageProperties.setHeader(RequestIdFilter.HEADER, message.getRequestId());
                        }
                        return rabbitMessage;
                    },
                    correlation
            );
            CorrelationData.Confirm confirm = correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            // Spring sets the returned message before completing the confirm, so this check is not racy.
            if (correlation.getReturned() != null) {
                failure = "returned: " + correlation.getReturned().getReplyText();
            } else if (!confirm.ack()) {
                failure = "nack: " + confirm.reason();
            } else {
                message.setStatus(OutboxStatus.PUBLISHED);
                message.setPublishedAt(Instant.now());
                outboxRepository.save(message);
                return true;
            }
        } catch (AmqpException | ExecutionException | TimeoutException ex) {
            failure = ex.toString();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            failure = "interrupted";
        }
        log.warn(
                "Registration outbox message not confirmed, will retry action=publish_outbox messageId={} aggregateId={} eventType={} reason={}",
                message.getId(),
                message.getAggregateId(),
                message.getEventType(),
                failure
        );
        return false;
    }
}
