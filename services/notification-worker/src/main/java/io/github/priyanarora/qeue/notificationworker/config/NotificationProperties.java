package io.github.priyanarora.qeue.notificationworker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "qeue.notification")
public record NotificationProperties(boolean smtpEnabled) {
}
