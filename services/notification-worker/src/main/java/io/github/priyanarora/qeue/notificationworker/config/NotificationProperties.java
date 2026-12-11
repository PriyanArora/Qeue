package io.github.priyanarora.qeue.notificationworker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "qeue.notification")
public record NotificationProperties(String from) {
    // Every email needs a sender, so a missing one stops the worker at startup
    public NotificationProperties {
        if (from == null || from.isBlank()) {
            throw new IllegalArgumentException("SMTP_FROM is required");
        }
    }
}
