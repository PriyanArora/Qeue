package io.github.priyanarora.qeue.notificationworker.notification;

public class NotificationDeliveryFailedException extends RuntimeException {
    public NotificationDeliveryFailedException(String message) {
        super(message);
    }
}
