package io.github.priyanarora.qeue.registrationservice.config;

import com.rabbitmq.client.Channel;
import jakarta.validation.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.listener.ListenerExecutionFailedException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.api.RabbitListenerErrorHandler;
import tools.jackson.core.JacksonException;

import java.time.DateTimeException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Classifies a listener failure once: a bad message parks at once, anything else waits in the next delay queue. */
public class ConsumerRetry implements RabbitListenerErrorHandler {
    public static final String DELAYS_PROPERTY = "qeue.rabbitmq.retry-delays";
    private static final Logger log = LoggerFactory.getLogger(ConsumerRetry.class);
    private static final List<Class<? extends Throwable>> PERMANENT_FAILURES = List.of(IllegalArgumentException.class,
            JacksonException.class, ValidationException.class, DateTimeException.class);
    private static final long CONFIRM_TIMEOUT_SECONDS = 5;
    private static final String DEATH_QUEUE = "queue";

    private final String queue;
    private final String deadLetterExchange;
    private final List<Duration> delays;
    private final List<String> delayQueues;
    private final RabbitTemplate rabbitTemplate;

    public ConsumerRetry(String queue, List<Duration> delays, RabbitTemplate rabbitTemplate) {
        if (delays.isEmpty()) {
            throw new IllegalArgumentException(DELAYS_PROPERTY + " must list at least one delay");
        }

        for (int step = 1; step < delays.size(); step++) {
            if (delays.get(step).compareTo(delays.get(step - 1)) <= 0) {
                throw new IllegalArgumentException(DELAYS_PROPERTY + " must grow at every step: " + delays);
            }
        }

        this.queue = queue;
        this.deadLetterExchange = queue + ".dlx";
        this.delays = delays;
        this.delayQueues = delays.stream().map(delay -> queue + ".retry." + delay.toMillis()).toList();
        this.rabbitTemplate = rabbitTemplate;
    }

    /** One queue per delay with a fixed TTL, each dead-lettering back to the consumer queue only. */
    public Declarables topology() {
        List<Declarable> declarables = new ArrayList<>();

        for (int step = 0; step < delays.size(); step++) {
            String delayQueue = delayQueues.get(step);
            declarables.add(QueueBuilder.durable(delayQueue)
                    .ttl(Math.toIntExact(delays.get(step).toMillis()))
                    .deadLetterExchange(deadLetterExchange)
                    .deadLetterRoutingKey(queue)
                    .build());
            declarables.add(queueBinding(delayQueue, delayQueue));
        }

        declarables.add(queueBinding(queue, queue));
        return new Declarables(declarables);
    }

    @Override
    public Object handleError(Message amqpMessage, Channel channel, org.springframework.messaging.Message<?> message,
                              ListenerExecutionFailedException exception) {
        Throwable cause = exception.getCause();
        int step = nextStep(amqpMessage);
        String reason = cause == null ? exception.getClass().getName() : cause.getClass().getName();

        if (isPermanent(cause) || step == delayQueues.size() || !sendToDelayQueue(amqpMessage, step)) {
            log.warn("Parked message action=park_message queue={} step={} messageId={} reason={}", queue, step,
                    amqpMessage.getMessageProperties().getMessageId(), reason, exception);
            throw new AmqpRejectAndDontRequeueException("Parked in the dead-letter queue", exception);
        }

        log.warn("Retrying message action=retry_message queue={} step={} messageId={} reason={}", queue, step,
                amqpMessage.getMessageProperties().getMessageId(), reason);
        // Acks the original, its copy now waits in the delay queue
        return null;
    }

    private static boolean isPermanent(Throwable cause) {
        return PERMANENT_FAILURES.stream().anyMatch(type -> type.isInstance(cause));
    }

    // The newest death names the delay queue the message just left, any other death starts over
    private int nextStep(Message amqpMessage) {
        List<Map<String, ?>> deaths = amqpMessage.getMessageProperties().getXDeathHeader();

        if (deaths == null || deaths.isEmpty()) {
            return 0;
        }

        return delayQueues.indexOf(String.valueOf(deaths.getFirst().get(DEATH_QUEUE))) + 1;
    }

    private boolean sendToDelayQueue(Message amqpMessage, int step) {
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());

        try {
            rabbitTemplate.send(deadLetterExchange, delayQueues.get(step), amqpMessage, correlation);
            CorrelationData.Confirm confirm = correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return confirm.ack() && correlation.getReturned() == null;
        } catch (AmqpException | ExecutionException | TimeoutException ex) {
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Binding queueBinding(String destination, String routingKey) {
        return new Binding(destination, Binding.DestinationType.QUEUE, deadLetterExchange, routingKey, null);
    }
}
