package io.github.priyanarora.qeue.notificationworker.notification;

import io.github.priyanarora.qeue.notificationworker.config.NotificationProperties;

import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Service
class NotificationDeliveryService {
    private static final Logger log = LoggerFactory.getLogger(NotificationDeliveryService.class);
    // For example Sun 8 Mar 2026, 11:00 ADT
    private static final DateTimeFormatter START = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm zzz",
            Locale.ENGLISH);
    private static final int PERMANENT_REPLY = 500;
    private static final String VERIFICATION_SUBJECT = "Confirm your Qeue email";
    private static final String VERIFY_PATH = "/verify#token=";
    private static final String RESET_SUBJECT = "Reset your Qeue password";
    private static final String RESET_PATH = "/reset#token=";
    private static final String VERIFICATION_BODY = "Confirm your Qeue email by opening this link: %s\n\n"
            + "The link works once and expires in 24 hours. If you did not sign up for Qeue, ignore this email.";
    private static final String RESET_BODY = "Reset your Qeue password by opening this link: %s\n\n"
            + "The link works once and expires in 1 hour. If you did not ask for it, ignore this email.";

    private final NotificationProperties properties;
    private final JavaMailSender mailSender;

    public NotificationDeliveryService(NotificationProperties properties, JavaMailSender mailSender) {
        this.properties = properties;
        this.mailSender = mailSender;
    }

    public NotificationDeliveryResult deliver(NotificationType type, RegistrationNotificationMessage message) {
        return send(type, message.attendeeEmail(), subjectFor(type, message), bodyFor(type, message),
                "registrationId=" + message.registrationId() + " eventId=" + message.eventId());
    }

    // The subject holds no token, and only the body carries the link
    public NotificationDeliveryResult deliverAccount(NotificationType type, AccountNotificationMessage message) {
        boolean reset = type == NotificationType.PASSWORD_RESET;
        String link = properties.webUrl() + (reset ? RESET_PATH : VERIFY_PATH) + message.token();
        String body = (reset ? RESET_BODY : VERIFICATION_BODY).formatted(link);
        return send(type, message.email(), reset ? RESET_SUBJECT : VERIFICATION_SUBJECT, body,
                "tokenId=" + message.tokenId());
    }

    private NotificationDeliveryResult send(NotificationType type,
                                            String recipient,
                                            String subject,
                                            String body,
                                            String source) {
        try {
            SimpleMailMessage email = new SimpleMailMessage();
            email.setTo(recipient);
            email.setFrom(properties.from());
            email.setSubject(subject);
            email.setText(body);
            mailSender.send(email);
            return new NotificationDeliveryResult(NotificationStatus.SENT, subject);
        } catch (MailException ex) {
            NotificationStatus status = recipientRejected(ex) ? NotificationStatus.REJECTED : NotificationStatus.FAILED;
            // SMTP rejections echo the address back, so it is masked
            String reason = String.valueOf(ex.getMessage())
                    .replaceAll("(?i)" + Pattern.quote(recipient), "<recipient>");
            log.warn("Notification delivery failed action=send_smtp type={} {} status={} reason={}",
                    type, source, status, reason);
            return new NotificationDeliveryResult(status, subject);
        }
    }

    // A 5xx reply to the recipient address will never change, anything else may pass on a later attempt
    private static boolean recipientRejected(MailException ex) {
        return ex instanceof MailSendException sendFailure && sendFailure.getFailedMessages().values().stream()
                .flatMap(failure -> Stream.<Throwable>iterate(failure, Objects::nonNull, Throwable::getCause))
                .anyMatch(cause -> cause instanceof SMTPAddressFailedException rejected
                        && rejected.getReturnCode() >= PERMANENT_REPLY);
    }

    private String subjectFor(NotificationType type, RegistrationNotificationMessage message) {
        String title = blank(message.eventTitle());
        return switch (type) {
            case REGISTRATION_CONFIRMED -> "Registration confirmed: " + title;
            case REGISTRATION_CANCELLED -> "Registration cancelled: " + title;
            case CHECK_IN_CONFIRMATION -> "Checked in: " + title;
            case EVENT_CANCELLED -> "Event cancelled: " + title;
            case ACCOUNT_VERIFICATION, PASSWORD_RESET -> throw new IllegalArgumentException("Not a registration email");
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
            case ACCOUNT_VERIFICATION, PASSWORD_RESET -> throw new IllegalArgumentException("Not a registration email");
        };
    }

    private String blank(String value) {
        return Objects.requireNonNullElse(value, "");
    }
}
