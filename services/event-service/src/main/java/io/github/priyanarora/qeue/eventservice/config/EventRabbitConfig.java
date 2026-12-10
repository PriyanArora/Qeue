package io.github.priyanarora.qeue.eventservice.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class EventRabbitConfig {
    public static final String EXCHANGE = "qeue.events";
    public static final String EVENT_PUBLISHED_ROUTING_KEY = "event.published.v1";
    public static final String EVENT_CANCELLED_ROUTING_KEY = "event.cancelled.v1";
    public static final String SURVEY_PUBLISHED_ROUTING_KEY = "survey.published.v1";

    @Bean
    TopicExchange eventExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }
}
