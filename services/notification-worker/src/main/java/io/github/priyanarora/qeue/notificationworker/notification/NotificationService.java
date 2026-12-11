package io.github.priyanarora.qeue.notificationworker.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationLogRepository notificationLogRepository;
    private final NotificationDeliveryService deliveryService;

    public NotificationService(NotificationLogRepository notificationLogRepository,
                               NotificationDeliveryService deliveryService) {
        this.notificationLogRepository = notificationLogRepository;
        this.deliveryService = deliveryService;
    }

    @Transactional(noRollbackFor = NotificationDeliveryFailedException.class)
    public void handleRegistrationMessage(RegistrationNotificationMessage message) {
        NotificationType notificationType = notificationTypeFor(message);

        NotificationLog notificationLog = notificationLogRepository
                .findByRegistrationIdAndNotificationType(message.registrationId(), notificationType)
                .orElseGet(NotificationLog::new);

        if (notificationLog.getStatus() == NotificationStatus.SENT
                || notificationLog.getStatus() == NotificationStatus.SKIPPED) {
            return;
        }

        deliver(notificationLog, message, notificationType);
    }

    // A missing or FAILED row is sent again and saved with the new status
    private void deliver(NotificationLog notificationLog,
                         RegistrationNotificationMessage message,
                         NotificationType notificationType) {
        NotificationDeliveryResult delivery = deliveryService.deliver(notificationType, message);

        notificationLog.setRegistrationId(message.registrationId());
        notificationLog.setEventId(message.eventId());
        notificationLog.setRecipientEmail(message.attendeeEmail());
        notificationLog.setNotificationType(notificationType);
        notificationLog.setStatus(delivery.status());
        notificationLog.setRenderedSubject(delivery.subject());
        notificationLog.setRenderedBody(delivery.body());
        notificationLogRepository.save(notificationLog);
        log.info(
                "Stored notification log action=create_notification_log type={} registrationId={} eventId={} status={}",
                notificationType,
                message.registrationId(),
                message.eventId(),
                delivery.status()
        );

        if (delivery.status() == NotificationStatus.FAILED) {
            throw new NotificationDeliveryFailedException(
                    "Notification delivery failed for " + message.registrationId());
        }
    }

    private NotificationType notificationTypeFor(RegistrationNotificationMessage message) {
        return switch (message.eventType()) {
            case "RegistrationConfirmed" -> NotificationType.REGISTRATION_CONFIRMED;
            case "RegistrationCancelled" -> cancellationTypeFor(message.reason());
            case "CheckInCompleted" -> NotificationType.CHECK_IN_CONFIRMATION;
            case null, default -> throw new IllegalArgumentException(
                    "Unsupported notification event type " + message.eventType());
        };
    }

    private NotificationType cancellationTypeFor(String reason) {
        return switch (reason) {
            case "ATTENDEE" -> NotificationType.REGISTRATION_CANCELLED;
            case "EVENT_CANCELLED" -> NotificationType.EVENT_CANCELLED;
            case null, default -> throw new IllegalArgumentException("Unsupported cancellation reason " + reason);
        };
    }
}
