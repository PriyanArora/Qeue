package io.github.priyanarora.qeue.notificationworker.notification;

import io.github.priyanarora.qeue.notificationworker.config.NotificationProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
class NotificationDeliveryService {
    private static final Logger log = LoggerFactory.getLogger(NotificationDeliveryService.class);
    // For example Sun 8 Mar 2026, 11:00 ADT
    private static final DateTimeFormatter START = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm zzz",
            Locale.ENGLISH);

    private final NotificationProperties properties;
    private final JavaMailSender mailSender;

    public NotificationDeliveryService(NotificationProperties properties, JavaMailSender mailSender) {
        this.properties = properties;
        this.mailSender = mailSender;
    }

    public NotificationDeliveryResult deliver(NotificationType type, RegistrationNotificationMessage message) {
        String subject = subjectFor(type, message);
        String body = bodyFor(type, message);

        if (!properties.smtpEnabled()) {
            log.info(
                    "Notification recorded without SMTP action=notification_log_only type={} registrationId={} "
                            + "eventId={}",
                    type,
                    message.registrationId(),
                    message.eventId()
            );
            return new NotificationDeliveryResult(NotificationStatus.SKIPPED, subject, body);
        }

        try {
            SimpleMailMessage email = new SimpleMailMessage();
            email.setTo(message.attendeeEmail());
            email.setFrom("noreply@qeue.local");
            email.setSubject(subject);
            email.setText(body);
            mailSender.send(email);
            return new NotificationDeliveryResult(NotificationStatus.SENT, subject, body);
        } catch (MailException ex) {
            // SMTP rejections echo the address back, so it is masked
            String reason = String.valueOf(ex.getMessage())
                    .replaceAll("(?i)" + Pattern.quote(message.attendeeEmail()), "<recipient>");
            log.warn(
                    "Notification delivery failed action=send_smtp type={} registrationId={} eventId={} reason={}",
                    type,
                    message.registrationId(),
                    message.eventId(),
                    reason
            );
            return new NotificationDeliveryResult(NotificationStatus.FAILED, subject, body);
        }
    }

    private String subjectFor(NotificationType type, RegistrationNotificationMessage message) {
        String title = blank(message.eventTitle());
        return switch (type) {
            case REGISTRATION_CONFIRMED -> "Registration confirmed: " + title;
            case REGISTRATION_CANCELLED -> "Registration cancelled: " + title;
            case CHECK_IN_CONFIRMATION -> "Checked in: " + title;
            case EVENT_CANCELLED -> "Event cancelled: " + title;
        };
    }

    private String bodyFor(NotificationType type, RegistrationNotificationMessage message) {
        String title = blank(message.eventTitle());
        return switch (type) {
            case REGISTRATION_CONFIRMED -> "Your registration for " + title + " is confirmed."
                    + " Start: " + START.withZone(ZoneId.of(message.timezone())).format(message.startsAt())
                    + ". Venue: " + blank(message.venueName())
                    + ". Type: " + blank(message.registrationTypeName()) + ".";
            case REGISTRATION_CANCELLED -> "Your registration for " + title + " was cancelled.";
            case CHECK_IN_CONFIRMATION -> "You are checked in for " + title + ".";
            case EVENT_CANCELLED -> title + " was cancelled.";
        };
    }

    private String blank(String value) {
        return value == null ? "" : value;
    }
}
