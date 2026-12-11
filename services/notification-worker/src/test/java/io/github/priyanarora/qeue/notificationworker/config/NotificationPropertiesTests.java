package io.github.priyanarora.qeue.notificationworker.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationPropertiesTests {
    @EnableConfigurationProperties(NotificationProperties.class)
    static class Config {
    }

    private static final String REQUIRED = "SMTP_FROM is required";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class);

    @Test
    void startupFailsWithoutWebUrl_NTF16() {
        runner.withPropertyValues("qeue.notification.from=noreply@qeue.test")
                .run(context -> assertThat(context).getFailure().rootCause().hasMessage("WEB_URL is required"));
    }

    @Test
    void startupFailsWithoutSmtpFrom_NTF16() {
        runner.run(context -> assertThat(context).getFailure().rootCause().hasMessage(REQUIRED));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void startupFailsOnBlankSmtpFrom_NTF16(String from) {
        runner.withPropertyValues("qeue.notification.from=" + from)
                .run(context -> assertThat(context).getFailure().rootCause().hasMessage(REQUIRED));
    }
}
