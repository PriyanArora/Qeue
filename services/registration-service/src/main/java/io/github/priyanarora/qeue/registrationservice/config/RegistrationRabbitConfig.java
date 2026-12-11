package io.github.priyanarora.qeue.registrationservice.config;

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
public class RegistrationRabbitConfig {
    public static final String EXCHANGE = "qeue.events";
    public static final String EVENT_PUBLISHED_ROUTING_KEY = "event.published.v1";
    public static final String EVENT_CANCELLED_ROUTING_KEY = "event.cancelled.v1";
    public static final String SURVEY_PUBLISHED_ROUTING_KEY = "survey.published.v1";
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

    @Bean
    ConsumerRetry inventoryRetry(@Value("${" + ConsumerRetry.DELAYS_PROPERTY + "}") List<Duration> retryDelays,
                                 RabbitTemplate rabbitTemplate) {
        return new ConsumerRetry(INVENTORY_QUEUE, retryDelays, rabbitTemplate);
    }

    @Bean
    Declarables inventoryRetryTopology(ConsumerRetry inventoryRetry) {
        return inventoryRetry.topology();
    }

    @Bean
    ContainerCustomizer<SimpleMessageListenerContainer> requestIdPerDelivery() {
        return container -> container.setAdviceChain(new RequestIdAdvice());
    }
}
