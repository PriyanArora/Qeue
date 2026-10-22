package com.pm.notificationworker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "qeue.notification")
public record NotificationProperties(boolean mailhogEnabled) {
}
