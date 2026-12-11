package io.github.priyanarora.qeue.notificationworker.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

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
        sendOnce(message.registrationId(), message.eventId(), message.attendeeEmail(), notificationType,
                () -> deliveryService.deliver(notificationType, message));
    }

    @Transactional(noRollbackFor = NotificationDeliveryFailedException.class)
    public void handleAccountMessage(AccountNotificationMessage message) {
        NotificationType notificationType = switch (message.eventType()) {
            case ACCOUNT_VERIFICATION_REQUESTED -> NotificationType.ACCOUNT_VERIFICATION;
            case PASSWORD_RESET_REQUESTED -> NotificationType.PASSWORD_RESET;
        };
        sendOnce(message.tokenId(), null, message.email(), notificationType,
                () -> deliveryService.deliverAccount(notificationType, message));
    }

    // A missing, FAILED or REJECTED row is sent again and saved with the new status, a SENT row is skipped
    private void sendOnce(UUID sourceId,
                          UUID eventId,
                          String recipientEmail,
                          NotificationType notificationType,
                          Supplier<NotificationDeliveryResult> send) {
        NotificationLog notificationLog = notificationLogRepository
                .findBySourceIdAndNotificationType(sourceId, notificationType)
                .orElseGet(NotificationLog::new);

        if (notificationLog.getStatus() == NotificationStatus.SENT) {
            return;
        }

        NotificationDeliveryResult delivery = send.get();
        notificationLog.setSourceId(sourceId);
        notificationLog.setEventId(eventId);
        notificationLog.setRecipientEmail(recipientEmail);
        notificationLog.setNotificationType(notificationType);
        notificationLog.setStatus(delivery.status());
        notificationLog.setRenderedSubject(delivery.subject());
        notificationLogRepository.save(notificationLog);
        log.info(
                "Stored notification log action=create_notification_log type={} sourceId={} eventId={} status={}",
                notificationType,
                sourceId,
                eventId,
                delivery.status()
        );

        if (delivery.status() == NotificationStatus.FAILED) {
            throw new NotificationDeliveryFailedException("Notification delivery failed for " + sourceId);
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
