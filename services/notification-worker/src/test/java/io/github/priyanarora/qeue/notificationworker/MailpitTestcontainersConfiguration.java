package io.github.priyanarora.qeue.notificationworker;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;

import java.net.URI;

/** One Mailpit per test run, so emails really go over SMTP and the tests read them back through its API. */
@TestConfiguration(proxyBeanMethods = false)
public class MailpitTestcontainersConfiguration {
    private static final int SMTP_PORT = 1025;
    private static final int API_PORT = 8025;
    // The same image as Compose
    private static final GenericContainer<?> MAILPIT = new GenericContainer<>("axllent/mailpit:v1.34")
            .withExposedPorts(SMTP_PORT, API_PORT)
            .withEnv("MP_ENABLE_CHAOS", "true");

    // No destroy method, so a closing context leaves the shared container running.
    @Bean(destroyMethod = "")
    GenericContainer<?> mailpit() {
        return MAILPIT;
    }

    @Bean
    DynamicPropertyRegistrar mailpitProperties(GenericContainer<?> mailpit) {
        return registry -> {
            registry.add("spring.mail.host", mailpit::getHost);
            registry.add("spring.mail.port", () -> mailpit.getMappedPort(SMTP_PORT));
        };
    }

    public static URI api(String pathAndQuery) {
        return URI.create("http://" + MAILPIT.getHost() + ":" + MAILPIT.getMappedPort(API_PORT) + pathAndQuery);
    }
}
