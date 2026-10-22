package com.pm.notificationworker;

import com.pm.notificationworker.messaging.RegistrationNotificationConsumer;
import com.pm.notificationworker.model.NotificationLog;
import com.pm.notificationworker.model.NotificationStatus;
import com.pm.notificationworker.model.NotificationType;
import com.pm.notificationworker.repository.NotificationLogRepository;
import org.junit.jupiter.api.Test;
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
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        assertThat(mvc.get().uri("/actuator/health/readiness")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("UP");
        assertThat(mvc.get().uri("/api/internal/health")).hasStatus(404);
    }

    @Test
    void recordsConfirmedNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(registrationMessage("RegistrationConfirmed", registrationId));

        var log = notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CONFIRMED)
                .orElseThrow();
        assertEquals(NotificationStatus.SKIPPED, log.getStatus());
        assertEquals("attendee@example.com", log.getRecipientEmail());
        assertEquals("Registration confirmed: Springfield Java Meetup", log.getRenderedSubject());
        assertTrue(log.getRenderedBody().contains("Your registration for Springfield Java Meetup is confirmed."));
    }

    @Test
    void recordsCancelledNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "ATTENDEE"));

        var log = notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CANCELLED)
                .orElseThrow();
        assertEquals(NotificationStatus.SKIPPED, log.getStatus());
        assertEquals("Registration cancelled: Springfield Java Meetup", log.getRenderedSubject());
    }

    @Test
    void recordsEventCancelledNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "EVENT_CANCELLED"));

        var log = notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.EVENT_CANCELLED)
                .orElseThrow();
        assertEquals(NotificationStatus.SKIPPED, log.getStatus());
        assertEquals("Event cancelled: Springfield Java Meetup", log.getRenderedSubject());
        assertThat(notificationLogRepository.existsByRegistrationIdAndNotificationType(
                registrationId, NotificationType.REGISTRATION_CANCELLED)).isFalse();
    }

    @Test
    void attendeeAndEventCancellationAreDedupedSeparately() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "ATTENDEE"));
        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "EVENT_CANCELLED"));

        assertThat(notificationLogRepository.findAll())
                .filteredOn(log -> log.getRegistrationId().equals(registrationId))
                .extracting(NotificationLog::getNotificationType)
                .containsExactlyInAnyOrder(NotificationType.REGISTRATION_CANCELLED, NotificationType.EVENT_CANCELLED);
    }

    @Test
    void rejectsCancellationWithoutKnownReason() throws Exception {
        UUID registrationId = UUID.randomUUID();

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(
                registrationMessage("RegistrationCancelled", registrationId)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "ORGANIZER")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(notificationLogRepository.findAll())
                .noneMatch(log -> log.getRegistrationId().equals(registrationId));
    }

    @Test
    void recordsCheckInConfirmationNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(registrationMessage("CheckInCompleted", registrationId));

        var log = notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.CHECK_IN_CONFIRMATION)
                .orElseThrow();
        assertEquals(NotificationStatus.SKIPPED, log.getStatus());
        assertEquals("Checked in: Springfield Java Meetup", log.getRenderedSubject());
    }

    @Test
    void duplicateMessageCreatesOneNotificationLog() throws Exception {
        UUID registrationId = UUID.randomUUID();
        String payload = registrationMessage("RegistrationConfirmed", registrationId);

        consumer.consumeRegistrationMessage(payload);
        consumer.consumeRegistrationMessage(payload);

        assertTrue(notificationLogRepository.existsByRegistrationIdAndNotificationType(
                registrationId,
                NotificationType.REGISTRATION_CONFIRMED
        ));
        long matchingLogs = notificationLogRepository.findAll()
                .stream()
                .filter(log -> log.getRegistrationId().equals(registrationId))
                .filter(log -> log.getNotificationType() == NotificationType.REGISTRATION_CONFIRMED)
                .count();
        assertEquals(1, matchingLogs);
    }

    @Test
    void logsNeverContainTheRecipientEmail(CapturedOutput output) throws Exception {
        consumer.consumeRegistrationMessage(registrationMessage("RegistrationConfirmed", UUID.randomUUID()));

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
                "attendeeId", UUID.randomUUID(),
                "attendeeEmail", "attendee@example.com",
                "status", eventType.equals("RegistrationCancelled") ? "CANCELLED" : "CONFIRMED",
                "createdAt", Instant.now()
        ));
    }
}
