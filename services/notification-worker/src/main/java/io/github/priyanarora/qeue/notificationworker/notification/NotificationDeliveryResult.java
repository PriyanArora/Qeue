package io.github.priyanarora.qeue.notificationworker.notification;

record NotificationDeliveryResult(
        NotificationStatus status,
        String subject,
        String body
) {
}
