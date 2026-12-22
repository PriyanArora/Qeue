package io.github.priyanarora.qeue.identityservice.config;

import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class IdentityRabbitConfig {
    public static final String EXCHANGE = "qeue.accounts";

    @Bean
    TopicExchange identityExchange() {
        return ExchangeBuilder.topicExchange(EXCHANGE).durable(true).build();
    }
}
