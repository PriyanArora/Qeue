package io.github.priyanarora.qeue.notificationworker.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final Duration RETENTION = Duration.ofDays(90);

    private final NotificationLogRepository notificationLogRepository;
    private final NotificationDeliveryService deliveryService;
    private final Clock clock;

    public NotificationService(NotificationLogRepository notificationLogRepository,
                               NotificationDeliveryService deliveryService,
                               Clock clock) {
        this.notificationLogRepository = notificationLogRepository;
        this.deliveryService = deliveryService;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    @Transactional
    public void deleteExpiredLogs() {
        notificationLogRepository.deleteCreatedBefore(clock.instant().minus(RETENTION));
    }

    @Transactional(noRollbackFor = NotificationDeliveryFailedException.class)
    public void handleRegistrationMessage(RegistrationNotificationMessage message) {
        NotificationType notificationType = notificationTypeFor(message);

        NotificationLog notificationLog = notificationLogRepository
                .findByRegistrationIdAndNotificationType(message.registrationId(), notificationType)
                .orElseGet(NotificationLog::new);

        if (notificationLog.getStatus() == NotificationStatus.SENT) {
            return;
        }

        deliver(notificationLog, message, notificationType);
    }

    // A missing, FAILED or REJECTED row is sent again and saved with the new status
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
            case CONFIRMED -> NotificationType.REGISTRATION_CONFIRMED;
            case CANCELLED -> cancellationTypeFor(message.reason());
            case CHECK_IN_COMPLETED -> NotificationType.CHECK_IN_CONFIRMATION;
        };
    }

    private NotificationType cancellationTypeFor(CancellationReason reason) {
        return switch (reason) {
            case ATTENDEE -> NotificationType.REGISTRATION_CANCELLED;
            case EVENT_CANCELLED -> NotificationType.EVENT_CANCELLED;
            case null -> throw new IllegalArgumentException("RegistrationCancelled without a reason");
        };
    }
}
