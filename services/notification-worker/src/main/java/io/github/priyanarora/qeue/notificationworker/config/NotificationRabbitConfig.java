package io.github.priyanarora.qeue.notificationworker.config;

import org.springframework.amqp.core.*;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import jakarta.validation.ValidationException;
import tools.jackson.core.JacksonException;

import java.util.List;

// Names are part of the message contract (contracts/asyncapi), so they are constants, not config.
@Configuration
@EnableConfigurationProperties(NotificationProperties.class)
public class NotificationRabbitConfig {
    public static final String EXCHANGE = "qeue.events";
    public static final String REGISTRATION_CONFIRMED_ROUTING_KEY = "registration.confirmed.v1";
    public static final String REGISTRATION_CANCELLED_ROUTING_KEY = "registration.cancelled.v1";
    public static final String CHECK_IN_COMPLETED_ROUTING_KEY = "checkin.completed.v1";
    public static final String NOTIFICATION_QUEUE = "notification.registration-events";
    public static final String DEAD_LETTER_EXCHANGE = "qeue.notifications.dlx";
    public static final String DEAD_LETTER_QUEUE = "notification.registration-events.dlq";
    public static final String DEAD_LETTER_ROUTING_KEY = "notification.registration-events.failed";

    @Bean
    TopicExchange eventExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    DirectExchange notificationDeadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    Queue notificationQueue() {
        return QueueBuilder.durable(NOTIFICATION_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    Queue notificationDeadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    Binding registrationConfirmedBinding(Queue notificationQueue, TopicExchange eventExchange) {
        return BindingBuilder.bind(notificationQueue).to(eventExchange).with(REGISTRATION_CONFIRMED_ROUTING_KEY);
    }

    @Bean
    Binding registrationCancelledBinding(Queue notificationQueue, TopicExchange eventExchange) {
        return BindingBuilder.bind(notificationQueue).to(eventExchange).with(REGISTRATION_CANCELLED_ROUTING_KEY);
    }

    @Bean
    Binding checkInCompletedBinding(Queue notificationQueue, TopicExchange eventExchange) {
        return BindingBuilder.bind(notificationQueue).to(eventExchange).with(CHECK_IN_COMPLETED_ROUTING_KEY);
    }

    @Bean
    Binding notificationDeadLetterBinding(Queue notificationDeadLetterQueue,
                                          DirectExchange notificationDeadLetterExchange) {
        return BindingBuilder.bind(notificationDeadLetterQueue)
                .to(notificationDeadLetterExchange)
                .with(DEAD_LETTER_ROUTING_KEY);
    }

    // A message that fails parsing or validation fails the same way every time, so it goes straight to the dead-letter queue
    // instead of holding up the messages behind it for the whole backoff (OUT-10).
    @Bean
    RabbitListenerRetrySettingsCustomizer badMessagesAreNotRetried() {
        return settings -> settings.setExceptionExcludes(List.of(IllegalArgumentException.class, JacksonException.class, ValidationException.class));
    }
}
