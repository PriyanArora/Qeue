package io.github.priyanarora.qeue.registrationservice.config;

import jakarta.validation.ValidationException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;

import java.util.List;

/** RabbitMQ names are fixed by the AsyncAPI contract, so they are constants, not settings. */
@Configuration
public class RegistrationRabbitConfig {
    public static final String EXCHANGE = "qeue.events";
    public static final String EVENT_PUBLISHED_ROUTING_KEY = "event.published.v1";
    public static final String EVENT_CANCELLED_ROUTING_KEY = "event.cancelled.v1";
    public static final String SURVEY_PUBLISHED_ROUTING_KEY = "survey.published.v1";
    public static final String REGISTRATION_CONFIRMED_ROUTING_KEY = "registration.confirmed.v1";
    public static final String REGISTRATION_CANCELLED_ROUTING_KEY = "registration.cancelled.v1";
    public static final String CHECK_IN_COMPLETED_ROUTING_KEY = "checkin.completed.v1";
    public static final String INVENTORY_QUEUE = "registration.event-inventory";
    public static final String DEAD_LETTER_EXCHANGE = "registration.event-inventory.dlx";
    public static final String DEAD_LETTER_QUEUE = "registration.event-inventory.dlq";
    public static final String DEAD_LETTER_ROUTING_KEY = "registration.event-inventory.failed";

    @Bean
    TopicExchange eventExchange() {
        return ExchangeBuilder.topicExchange(EXCHANGE).durable(true).build();
    }

    @Bean
    DirectExchange inventoryDeadLetterExchange() {
        return ExchangeBuilder.directExchange(DEAD_LETTER_EXCHANGE).durable(true).build();
    }

    @Bean
    Queue inventoryQueue() {
        return QueueBuilder.durable(INVENTORY_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    Queue inventoryDeadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    Binding eventPublishedInventoryBinding(Queue inventoryQueue, TopicExchange eventExchange) {
        return BindingBuilder.bind(inventoryQueue).to(eventExchange).with(EVENT_PUBLISHED_ROUTING_KEY);
    }

    @Bean
    Binding eventCancelledInventoryBinding(Queue inventoryQueue, TopicExchange eventExchange) {
        return BindingBuilder.bind(inventoryQueue).to(eventExchange).with(EVENT_CANCELLED_ROUTING_KEY);
    }

    @Bean
    Binding surveyPublishedInventoryBinding(Queue inventoryQueue, TopicExchange eventExchange) {
        return BindingBuilder.bind(inventoryQueue).to(eventExchange).with(SURVEY_PUBLISHED_ROUTING_KEY);
    }

    @Bean
    Binding inventoryDeadLetterBinding(Queue inventoryDeadLetterQueue, DirectExchange inventoryDeadLetterExchange) {
        return BindingBuilder.bind(inventoryDeadLetterQueue)
                .to(inventoryDeadLetterExchange)
                .with(DEAD_LETTER_ROUTING_KEY);
    }

    // A bad message fails the same way every time, so it skips the backoff and goes straight to the dead-letter queue
    @Bean
    RabbitListenerRetrySettingsCustomizer badMessagesAreNotRetried() {
        return settings -> settings.setExceptionExcludes(
                List.of(IllegalArgumentException.class, JacksonException.class, ValidationException.class));
    }
}
