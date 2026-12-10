package io.github.priyanarora.qeue.registrationservice.config;

import org.springframework.amqp.core.*;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import jakarta.validation.ValidationException;
import tools.jackson.core.JacksonException;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.List;

/** RabbitMQ names are fixed by the AsyncAPI contract, so they are constants, not settings. */
@Configuration
@EnableScheduling
public class RegistrationRabbitConfig {
    public static final String EXCHANGE = "qeue.events";
    public static final String EVENT_PUBLISHED_ROUTING_KEY = "event.published.v1";
    public static final String EVENT_CANCELLED_ROUTING_KEY = "event.cancelled.v1";
    public static final String SURVEY_PUBLISHED_ROUTING_KEY = "survey.published.v1";
    public static final String REGISTRATION_CONFIRMED_ROUTING_KEY = "registration.confirmed.v1";
    public static final String REGISTRATION_CANCELLED_ROUTING_KEY = "registration.cancelled.v1";
    public static final String CHECK_IN_COMPLETED_ROUTING_KEY = "checkin.completed.v1";
    public static final String INVENTORY_QUEUE = "registration.event-inventory";
    public static final String INVENTORY_DEAD_LETTER_EXCHANGE = "qeue.events.dlx";
    public static final String INVENTORY_DEAD_LETTER_QUEUE = "registration.event-inventory.dlq";
    public static final String INVENTORY_DEAD_LETTER_ROUTING_KEY = "registration.event-inventory.failed";

    @Bean
    TopicExchange eventExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    DirectExchange inventoryDeadLetterExchange() {
        return new DirectExchange(INVENTORY_DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    Queue inventoryQueue() {
        return QueueBuilder.durable(INVENTORY_QUEUE)
                .deadLetterExchange(INVENTORY_DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(INVENTORY_DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    Queue inventoryDeadLetterQueue() {
        return QueueBuilder.durable(INVENTORY_DEAD_LETTER_QUEUE).build();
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
        return BindingBuilder.bind(inventoryDeadLetterQueue).to(inventoryDeadLetterExchange).with(INVENTORY_DEAD_LETTER_ROUTING_KEY);
    }

    // A message that fails parsing or validation fails the same way every time, so it goes straight to the dead-letter queue
    // instead of holding up the messages behind it for the whole backoff (OUT-10).
    @Bean
    RabbitListenerRetrySettingsCustomizer badMessagesAreNotRetried() {
        return settings -> settings.setExceptionExcludes(List.of(IllegalArgumentException.class, JacksonException.class, ValidationException.class));
    }
}
