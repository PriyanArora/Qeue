package io.github.priyanarora.qeue.notificationworker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "qeue.notification")
public record NotificationProperties(String from, String webUrl) {
    // Every email needs a sender and every link a base, so a missing one stops the worker at startup
    public NotificationProperties {
        if (from == null || from.isBlank()) {
            throw new IllegalArgumentException("SMTP_FROM is required");
        }

        if (webUrl == null || webUrl.isBlank()) {
            throw new IllegalArgumentException("WEB_URL is required");
        }
    }
}
