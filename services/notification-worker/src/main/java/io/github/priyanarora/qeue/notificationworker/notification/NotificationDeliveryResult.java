package io.github.priyanarora.qeue.notificationworker.notification;

public record NotificationDeliveryResult(
        NotificationStatus status,
        String subject,
        String body
) {
}
