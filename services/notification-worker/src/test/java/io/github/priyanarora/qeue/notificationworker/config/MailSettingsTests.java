package io.github.priyanarora.qeue.notificationworker.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.mail.autoconfigure.MailProperties;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MailSettingsTests {
    private static final Map<String, Object> PROD_OVERLAY_SMTP = Map.of(
            "SPRING_MAIL_PORT", "587",
            "SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH", "true",
            "SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE", "true",
            "SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED", "true");

    @Test
    void startTlsSettingsBindFromEnvironment_PLT24() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource(
                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, PROD_OVERLAY_SMTP));
        Binder binder = new Binder(ConfigurationPropertySources.get(environment));

        MailProperties mail = binder.bind("spring.mail", MailProperties.class).get();

        assertThat(mail.getPort()).isEqualTo(587);
        assertThat(mail.getProperties()).containsOnly(
                Map.entry("mail.smtp.auth", "true"),
                Map.entry("mail.smtp.starttls.enable", "true"),
                Map.entry("mail.smtp.starttls.required", "true"));
    }
}
