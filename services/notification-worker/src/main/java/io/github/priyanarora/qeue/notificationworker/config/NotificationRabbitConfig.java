package io.github.priyanarora.qeue.notificationworker.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.ContainerCustomizer;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;

/** RabbitMQ names are fixed by the AsyncAPI contract, so they are constants, not settings. */
@Configuration
public class NotificationRabbitConfig {
    public static final String EXCHANGE = "qeue.events";
    public static final String REGISTRATION_CONFIRMED_ROUTING_KEY = "registration.confirmed.v1";
    public static final String REGISTRATION_CANCELLED_ROUTING_KEY = "registration.cancelled.v1";
    public static final String CHECK_IN_COMPLETED_ROUTING_KEY = "checkin.completed.v1";
    public static final String NOTIFICATION_QUEUE = "notification.registration-events";
    public static final String DEAD_LETTER_EXCHANGE = "notification.registration-events.dlx";
    public static final String DEAD_LETTER_QUEUE = "notification.registration-events.dlq";
    public static final String DEAD_LETTER_ROUTING_KEY = "notification.registration-events.failed";
    public static final String ACCOUNT_EXCHANGE = "qeue.accounts";
    public static final String ACCOUNT_VERIFICATION_ROUTING_KEY = "account.verification-requested.v1";
    public static final String PASSWORD_RESET_ROUTING_KEY = "account.password-reset-requested.v1";
    public static final String ACCOUNT_QUEUE = "notification.account-events";
    public static final String ACCOUNT_DEAD_LETTER_EXCHANGE = "notification.account-events.dlx";
    public static final String ACCOUNT_DEAD_LETTER_QUEUE = "notification.account-events.dlq";
    public static final String ACCOUNT_DEAD_LETTER_ROUTING_KEY = "notification.account-events.failed";

    @Bean
    TopicExchange eventExchange() {
        return ExchangeBuilder.topicExchange(EXCHANGE).durable(true).build();
    }

    @Bean
    DirectExchange notificationDeadLetterExchange() {
        return ExchangeBuilder.directExchange(DEAD_LETTER_EXCHANGE).durable(true).build();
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
    Binding notificationDeadLetterBinding(
            Queue notificationDeadLetterQueue,
            DirectExchange notificationDeadLetterExchange) {
        return BindingBuilder.bind(notificationDeadLetterQueue)
                .to(notificationDeadLetterExchange)
                .with(DEAD_LETTER_ROUTING_KEY);
    }

    @Bean
    ConsumerRetry notificationRetry(@Value("${" + ConsumerRetry.DELAYS_PROPERTY + "}") List<Duration> retryDelays,
                                    RabbitTemplate rabbitTemplate) {
        return new ConsumerRetry(NOTIFICATION_QUEUE, retryDelays, rabbitTemplate);
    }

    @Bean
    Declarables notificationRetryTopology(ConsumerRetry notificationRetry) {
        return notificationRetry.topology();
    }

    // Account messages have their own exchange, queue, dead-letter queue and delay queues
    @Bean
    Declarables accountQueues() {
        TopicExchange accountExchange = ExchangeBuilder.topicExchange(ACCOUNT_EXCHANGE).durable(true).build();
        DirectExchange deadLetterExchange =
                ExchangeBuilder.directExchange(ACCOUNT_DEAD_LETTER_EXCHANGE).durable(true).build();
        Queue queue = QueueBuilder.durable(ACCOUNT_QUEUE)
                .deadLetterExchange(ACCOUNT_DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(ACCOUNT_DEAD_LETTER_ROUTING_KEY)
                .build();
        Queue deadLetterQueue = QueueBuilder.durable(ACCOUNT_DEAD_LETTER_QUEUE).build();
        return new Declarables(
                accountExchange,
                deadLetterExchange,
                queue,
                deadLetterQueue,
                BindingBuilder.bind(queue).to(accountExchange).with(ACCOUNT_VERIFICATION_ROUTING_KEY),
                BindingBuilder.bind(queue).to(accountExchange).with(PASSWORD_RESET_ROUTING_KEY),
                BindingBuilder.bind(deadLetterQueue).to(deadLetterExchange).with(ACCOUNT_DEAD_LETTER_ROUTING_KEY));
    }

    @Bean
    ConsumerRetry accountRetry(@Value("${" + ConsumerRetry.DELAYS_PROPERTY + "}") List<Duration> retryDelays,
                               RabbitTemplate rabbitTemplate) {
        return new ConsumerRetry(ACCOUNT_QUEUE, retryDelays, rabbitTemplate);
    }

    @Bean
    Declarables accountRetryTopology(ConsumerRetry accountRetry) {
        return accountRetry.topology();
    }

    @Bean
    ContainerCustomizer<SimpleMessageListenerContainer> requestIdPerDelivery() {
        return container -> container.setAdviceChain(new RequestIdAdvice());
    }
}
