package io.github.priyanarora.qeue.notificationworker;

import io.github.priyanarora.qeue.notificationworker.notification.NotificationLog;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationLogRepository;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationStatus;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationType;
import io.github.priyanarora.qeue.notificationworker.notification.RegistrationNotificationConsumer;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.ObjectMapper;

import java.net.ServerSocket;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

// A restarted cached context starts the disabled listener; port 1 keeps it off any real local broker.
@SpringBootTest(properties = "spring.rabbitmq.port=1")
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class NotificationWorkerIntegrationTests {

    @Autowired
    private RegistrationNotificationConsumer consumer;

    @Autowired
    private NotificationLogRepository notificationLogRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JavaMailSenderImpl mailSender;

    @Autowired
    private MockMvcTester mvc;

    @Test
    void servesOnlyActuatorHealthOverHttp() {
        assertThat(mvc.get().uri("/actuator/health/liveness")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("UP");
        assertThat(mvc.get().uri("/api/internal/health")).hasStatus(404);
    }

    // The broker on port 1 is unreachable, so readiness (db, rabbit) is DOWN while liveness stays UP.
    @Test
    void readinessIsDownWhenTheBrokerIsUnreachable() {
        assertThat(mvc.get().uri("/actuator/health/readiness")).hasStatus(503)
                .bodyJson().extractingPath("$.status").isEqualTo("DOWN");
    }

    @Test
    void requestIdFromTheMessageHeaderTagsLogsAndIsClearedAfterwards(CapturedOutput output) throws Exception {
        consumer.consumeRegistrationMessage(registrationMessage("RegistrationConfirmed", UUID.randomUUID()), "req-42");

        assertThat(output.getAll()).contains("[req-42]").contains("action=create_notification_log");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void recordsConfirmedNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        Map<String, Object> payload = payload("RegistrationConfirmed", registrationId);
        payload.put("startsAt", "2026-11-20T18:00:00Z");
        payload.put("venueName", "Halifax Central Library");
        payload.put("registrationTypeName", "General");

        consumer.consumeRegistrationMessage(objectMapper.writeValueAsString(payload), null);

        var log = notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CONFIRMED)
                .orElseThrow();
        assertThat(log.getStatus()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(log.getRecipientEmail()).isEqualTo("attendee@example.com");
        assertThat(log.getRenderedSubject()).isEqualTo("Registration confirmed: Springfield Java Meetup");
        assertThat(log.getRenderedBody()).isEqualTo("Your registration for Springfield Java Meetup is confirmed. "
                + "Start: 2026-11-20T18:00:00Z. Venue: Halifax Central Library. Type: General.");
    }

    @Test
    void recordsCancelledNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "ATTENDEE"), null);

        var log = notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CANCELLED)
                .orElseThrow();
        assertThat(log.getStatus()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(log.getRenderedSubject()).isEqualTo("Registration cancelled: Springfield Java Meetup");
    }

    @Test
    void recordsEventCancelledNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "EVENT_CANCELLED"), null);

        var log = notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.EVENT_CANCELLED)
                .orElseThrow();
        assertThat(log.getStatus()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(log.getRenderedSubject()).isEqualTo("Event cancelled: Springfield Java Meetup");
        assertThat(notificationLogRepository.findByRegistrationIdAndNotificationType(
                registrationId, NotificationType.REGISTRATION_CANCELLED)).isEmpty();
    }

    @Test
    void attendeeAndEventCancellationAreDedupedSeparately() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "ATTENDEE"), null);
        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "EVENT_CANCELLED"), null);

        assertThat(notificationLogRepository.findAll())
                .filteredOn(log -> log.getRegistrationId().equals(registrationId))
                .extracting(NotificationLog::getNotificationType)
                .containsExactlyInAnyOrder(NotificationType.REGISTRATION_CANCELLED, NotificationType.EVENT_CANCELLED);
    }

    @Test
    void rejectsCancellationWithoutKnownReason() throws Exception {
        UUID registrationId = UUID.randomUUID();

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(
                registrationMessage("RegistrationCancelled", registrationId), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "ORGANIZER"), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(notificationLogRepository.findAll())
                .noneMatch(log -> log.getRegistrationId().equals(registrationId));
    }

    @Test
    void recordsCheckInConfirmationNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(registrationMessage("CheckInCompleted", registrationId), null);

        var log = notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.CHECK_IN_CONFIRMATION)
                .orElseThrow();
        assertThat(log.getStatus()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(log.getRenderedSubject()).isEqualTo("Checked in: Springfield Java Meetup");
    }

    @Test
    void duplicateMessageCreatesOneNotificationLog() throws Exception {
        UUID registrationId = UUID.randomUUID();
        String payload = registrationMessage("RegistrationConfirmed", registrationId);

        consumer.consumeRegistrationMessage(payload, null);
        consumer.consumeRegistrationMessage(payload, null);

        assertThat(notificationLogRepository.findAll())
                .filteredOn(log -> log.getRegistrationId().equals(registrationId))
                .singleElement()
                .extracting(NotificationLog::getNotificationType)
                .isEqualTo(NotificationType.REGISTRATION_CONFIRMED);
    }

    @Test
    void rejectsUnknownTypeAndMissingRequiredFields() throws Exception {
        UUID registrationId = UUID.randomUUID();

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(registrationMessage("EventReminder", registrationId), null))
                .isInstanceOf(IllegalArgumentException.class);
        for (String field : new String[]{"eventType", "registrationId", "eventId", "eventTitle", "attendeeEmail"}) {
            Map<String, Object> payload = payload("RegistrationConfirmed", registrationId);
            payload.remove(field);
            assertThatThrownBy(() -> consumer.consumeRegistrationMessage(objectMapper.writeValueAsString(payload), null))
                    .as(field)
                    .isInstanceOf(ConstraintViolationException.class)
                    .hasMessageContaining(field + ": must not be");
        }
        assertThat(notificationLogRepository.findAll())
                .noneMatch(log -> log.getRegistrationId().equals(registrationId));
    }

    @Test
    void logsNeverContainTheRecipientEmail(CapturedOutput output) throws Exception {
        consumer.consumeRegistrationMessage(registrationMessage("RegistrationConfirmed", UUID.randomUUID()), null);

        assertThat(output.getAll()).contains("action=notification_log_only").doesNotContain("attendee@example.com");
    }

    @Test
    void silentSmtpServerFailsTheSendInsteadOfHanging() throws Exception {
        // The OS accepts the TCP connection, but no SMTP greeting ever arrives.
        try (ServerSocket silentSmtp = new ServerSocket(0)) {
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setJavaMailProperties(mailSender.getJavaMailProperties());
            sender.setHost("localhost");
            sender.setPort(silentSmtp.getLocalPort());
            SimpleMailMessage email = new SimpleMailMessage();
            email.setTo("attendee@example.com");
            email.setText("hello");

            assertTimeoutPreemptively(Duration.ofSeconds(15), () ->
                    assertThatThrownBy(() -> sender.send(email)).isInstanceOf(MailSendException.class));
        }
    }

    private String registrationMessage(String eventType, UUID registrationId) throws Exception {
        return objectMapper.writeValueAsString(payload(eventType, registrationId));
    }

    private String cancelledMessage(UUID registrationId, String reason) throws Exception {
        Map<String, Object> payload = payload("RegistrationCancelled", registrationId);
        payload.put("reason", reason);
        return objectMapper.writeValueAsString(payload);
    }

    private Map<String, Object> payload(String eventType, UUID registrationId) {
        return new HashMap<>(Map.of(
                "eventType", eventType,
                "registrationId", registrationId,
                "eventId", UUID.randomUUID(),
                "eventTitle", "Springfield Java Meetup",
                "attendeeEmail", "attendee@example.com"
        ));
    }
}
