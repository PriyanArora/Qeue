package io.github.priyanarora.qeue.registrationservice;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** One live broker per test run, imported only by the contexts that need one. */
@TestConfiguration(proxyBeanMethods = false)
public class RabbitTestcontainersConfiguration {
    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.4-management-alpine");

    // No destroy method, so a closing context leaves the shared container running.
    @Bean(destroyMethod = "")
    @ServiceConnection
    RabbitMQContainer rabbit() {
        return RABBIT;
    }
}
