package io.github.priyanarora.qeue.identityservice;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** One Postgres per test run, shared by every context and removed by Testcontainers when the JVM exits. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    // No destroy method, so a closing context leaves the shared container running.
    @Bean(destroyMethod = "")
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return POSTGRES;
    }

    // Goes through the base64: mapping in application.properties, as Compose and k8s set it
    @Bean
    DynamicPropertyRegistrar signingKey() {
        return registry -> registry.add("IDENTITY_JWT_PRIVATE_KEY", TestKeys::base64PrivatePem);
    }
}
