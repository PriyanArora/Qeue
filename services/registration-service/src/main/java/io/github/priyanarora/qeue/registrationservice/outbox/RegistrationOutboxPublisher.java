package io.github.priyanarora.qeue.registrationservice.outbox;

import io.github.priyanarora.qeue.registrationservice.web.RequestIdFilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig.EXCHANGE;

@Component
public class RegistrationOutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(RegistrationOutboxPublisher.class);
    private static final long CONFIRM_TIMEOUT_SECONDS = 5;
    private static final long PUBLISH_INTERVAL_MS = 5000;
    private static final int BATCH_SIZE = 100;
    private static final Duration RETENTION = Duration.ofDays(7);

    private final RegistrationOutboxRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;
    private final boolean publisherEnabled;
    private final Clock clock;

    public RegistrationOutboxPublisher(
            RegistrationOutboxRepository outboxRepository,
            RabbitTemplate rabbitTemplate,
            @Value("${qeue.rabbitmq.publisher-enabled}") boolean publisherEnabled,
            Clock clock) {
        this.outboxRepository = outboxRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.publisherEnabled = publisherEnabled;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = PUBLISH_INTERVAL_MS)
    public void publishPendingIfEnabled() {
        if (publisherEnabled) {
            publishPending();
        }
    }

    // Keeps going while a whole batch went out, so a backlog does not wait one interval per batch.
    public int publishPending() {
        // Deletes before the drain, so retention also runs while the broker is down
        outboxRepository.deletePublishedBefore(clock.instant().minus(RETENTION));
        int total = 0;
        int sent;

        do {
            sent = publishBatch();
            total += sent;
        } while (sent == BATCH_SIZE);

        return total;
    }

    // ponytail: single replica, add FOR UPDATE SKIP LOCKED when replicas > 1
    private int publishBatch() {
        List<RegistrationOutboxMessage> pending =
                outboxRepository.findByStatusOrderBySeqAsc(OutboxStatus.PENDING, Limit.of(BATCH_SIZE));
        int publishedCount = 0;

        for (RegistrationOutboxMessage message : pending) {
            if (!publishOne(message)) {
                // Stops so later rows never overtake this one, and the next run retries it
                break;
            }

            publishedCount++;
        }

        return publishedCount;
    }

    // ponytail: one confirm and one row save per message, use a @Modifying update when volume needs it
    private boolean publishOne(RegistrationOutboxMessage message) {
        CorrelationData correlation = new CorrelationData(message.getId().toString());
        MessagePostProcessor addHeaders = rabbitMessage -> {
            MessageProperties messageProperties = rabbitMessage.getMessageProperties();
            messageProperties.setMessageId(message.getId().toString());
            messageProperties.setContentType(MessageProperties.CONTENT_TYPE_JSON);

            if (message.getRequestId() != null) {
                messageProperties.setHeader(RequestIdFilter.HEADER, message.getRequestId());
            }

            return rabbitMessage;
        };

        try {
            rabbitTemplate.convertAndSend(
                    EXCHANGE, message.getRoutingKey(), message.getPayloadJson(), addHeaders, correlation);
            CorrelationData.Confirm confirm = correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);

            // Spring sets the returned message before completing the future, so this check is not racy
            if (!confirm.ack() || correlation.getReturned() != null) {
                logRetry(message, confirm.ack() ? "returned: no queue bound" : "nack: " + confirm.reason());
                return false;
            }
        } catch (AmqpException | ExecutionException | TimeoutException ex) {
            logRetry(message, ex.toString());
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }

        message.markPublished(clock.instant());
        outboxRepository.save(message);
        return true;
    }

    private void logRetry(RegistrationOutboxMessage message, String reason) {
        log.warn(
                "Outbox message not confirmed, will retry action=publish_outbox messageId={} aggregateId={} "
                        + "eventType={} reason={}",
                message.getId(),
                message.getAggregateId(),
                message.getEventType(),
                reason
        );
    }
}
