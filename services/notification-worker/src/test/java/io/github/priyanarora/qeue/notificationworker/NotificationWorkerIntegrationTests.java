package io.github.priyanarora.qeue.notificationworker;

import io.github.priyanarora.qeue.notificationworker.notification.AccountNotificationConsumer;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationLog;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationLogRepository;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationService;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationStatus;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationType;
import io.github.priyanarora.qeue.notificationworker.notification.RegistrationNotificationConsumer;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.MDC;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

// A restarted cached context starts the disabled listener, and port 1 keeps it off any real local broker
@SpringBootTest(properties = "spring.rabbitmq.port=1")
@Import({TestcontainersConfiguration.class, MailpitTestcontainersConfiguration.class})
@AutoConfigureMockMvc
@AutoConfigureMetrics
@ExtendWith(OutputCaptureExtension.class)
class NotificationWorkerIntegrationTests {
    private static final String RESET_MESSAGE = "PasswordResetRequested";
    // Set in the test config
    private static final String CONFIGURED_FROM = "noreply@qeue.test";
    private static final String CONFIGURED_WEB_URL = "https://web.qeue.test";
    // A fixed past clock, so the startup retention run deletes nothing the other tests wrote
    private static final Instant NOW = Instant.parse("2026-06-01T00:00:00Z");
    private static final Duration RETENTION = Duration.ofDays(90);
    private static final String CONFIRMED_BODY = "Your registration for Springfield Java Meetup is confirmed. ";

    @TestBean
    private Clock clock;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private RegistrationNotificationConsumer consumer;

    @Autowired
    private AccountNotificationConsumer accountConsumer;

    @Autowired
    private NotificationLogRepository notificationLogRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JavaMailSenderImpl mailSender;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    @ParameterizedTest
    @CsvSource({
            "PROMOTION, SENT, true",
            "REGISTRATION_CONFIRMED, QUEUED, true",
            "REGISTRATION_CONFIRMED, SKIPPED, true",
            "REGISTRATION_CONFIRMED, SENT, false",
            "ACCOUNT_VERIFICATION, SENT, true",
            "PASSWORD_RESET, SENT, true"
    })
    void databaseRejectsInvalidNotificationRow_NTF3(String type, String status, boolean withEventId) {
        UUID eventId = withEventId ? UUID.randomUUID() : null;

        assertThatThrownBy(() -> jdbcTemplate.update("insert into notification_log "
                        + "(id, source_id, event_id, recipient_email, notification_type, status, created_at) "
                        + "values (?, ?, ?, 'row@example.com', ?, ?, now())",
                UUID.randomUUID(), UUID.randomUUID(), eventId, type, status))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void accountVerificationEmailCarriesTheLink_NTF15() throws Exception {
        String email = uniqueAttendee();
        String token = uniqueToken();

        accountConsumer.consumeAccountMessage(accountMessage(UUID.randomUUID(), email, token));

        JsonNode sent = emailsTo(email);
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).path("Subject").asString()).isEqualTo("Confirm your Qeue email").doesNotContain(token);
        assertThat(emailBodyTo(email)).contains(CONFIGURED_WEB_URL + "/verify#token=" + token)
                .contains("works once and expires in 24 hours");
    }

    @Test
    void passwordResetEmailCarriesTheLink_NTF15() throws Exception {
        String email = uniqueAttendee();
        String token = uniqueToken();

        accountConsumer.consumeAccountMessage(objectMapper.writeValueAsString(
                accountPayload(RESET_MESSAGE, UUID.randomUUID(), email, token)));

        JsonNode sent = emailsTo(email);
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).path("Subject").asString()).isEqualTo("Reset your Qeue password").doesNotContain(token);
        assertThat(emailBodyTo(email)).contains(CONFIGURED_WEB_URL + "/reset#token=" + token)
                .contains("works once and expires in 1 hour");
    }

    @ParameterizedTest
    @CsvSource({
            "AccountVerificationRequested, ACCOUNT_VERIFICATION",
            "PasswordResetRequested, PASSWORD_RESET"
    })
    void accountEmailLogStoresNoToken_NTF15(String eventType, NotificationType type) throws Exception {
        UUID tokenId = UUID.randomUUID();
        String token = uniqueToken();

        accountConsumer.consumeAccountMessage(objectMapper.writeValueAsString(
                accountPayload(eventType, tokenId, uniqueAttendee(), token)));

        NotificationLog notification = notificationLogRepository
                .findBySourceIdAndNotificationType(tokenId, type)
                .orElseThrow();
        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(notification.getEventId()).isNull();
        assertThat(jdbcTemplate.queryForList("SELECT * FROM notification_log WHERE source_id = ?", tokenId))
                .singleElement()
                .satisfies(row -> assertThat(row.values()).noneMatch(value -> String.valueOf(value).contains(token)));
    }

    @Test
    void duplicateAccountMessageSendsOneEmail_NTF5() throws Exception {
        UUID tokenId = UUID.randomUUID();
        String email = uniqueAttendee();
        String message = accountMessage(tokenId, email, uniqueToken());

        accountConsumer.consumeAccountMessage(message);
        accountConsumer.consumeAccountMessage(message);

        assertThat(emailsTo(email)).hasSize(1);
        assertThat(notificationLogRepository.findAll())
                .filteredOn(notification -> notification.getSourceId().equals(tokenId))
                .hasSize(1);
    }

    @Test
    void accountEmailLogsNeverContainTheToken_NTF13(CapturedOutput output) throws Exception {
        String email = uniqueAttendee();
        String token = uniqueToken();

        accountConsumer.consumeAccountMessage(accountMessage(UUID.randomUUID(), email, token));

        assertThat(output.getAll()).contains("type=ACCOUNT_VERIFICATION").contains("status=SENT")
                .doesNotContain(token)
                .doesNotContain(email);
    }

    @ParameterizedTest
    @CsvSource({"token", "tokenId", "email", "eventType"})
    void accountMessageMissingAFieldIsRejected_NTF4(String field) throws Exception {
        UUID tokenId = UUID.randomUUID();
        Map<String, Object> payload = accountPayload(tokenId, uniqueAttendee(), uniqueToken());
        payload.remove(field);

        assertThatThrownBy(() -> accountConsumer.consumeAccountMessage(objectMapper.writeValueAsString(payload)))
                .isInstanceOf(ConstraintViolationException.class)
                .hasMessageContaining(field + ": must not be");
        assertThat(notificationLogRepository.findAll())
                .noneMatch(notification -> notification.getSourceId().equals(tokenId));
    }

    @Test
    void servesOnlyActuatorHealthOverHttp() {
        assertThat(mvc.get().uri("/actuator/health/liveness")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("UP");
        assertThat(mvc.get().uri("/api/internal/health")).hasStatus(404);
    }

    @Test
    void prometheusEndpointExposesHttpMetrics_OBS1() {
        assertThat(mvc.get().uri("/actuator/health/liveness")).hasStatusOk();

        assertThat(mvc.get().uri("/actuator/prometheus")).hasStatusOk()
                .bodyText()
                .contains("uri=\"/actuator/health/**\"");
    }

    // The broker on port 1 is unreachable, so readiness (db, rabbit) is DOWN while liveness stays UP.
    @Test
    void readinessIsDownWhenTheBrokerIsUnreachable() {
        assertThat(mvc.get().uri("/actuator/health/readiness")).hasStatus(503)
                .bodyJson().extractingPath("$.status").isEqualTo("DOWN");
    }

    @Test
    void recordsConfirmedNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();
        String attendee = uniqueAttendee();

        Map<String, Object> payload = payload("RegistrationConfirmed", registrationId);
        payload.put("attendeeEmail", attendee);
        payload.put("venueName", "Halifax Central Library");
        payload.put("registrationTypeName", "General");

        consumer.consumeRegistrationMessage(objectMapper.writeValueAsString(payload));

        NotificationLog notification = notificationLogRepository
                .findBySourceIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CONFIRMED)
                .orElseThrow();
        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(notification.getRecipientEmail()).isEqualTo(attendee);
        assertThat(notification.getRenderedSubject()).isEqualTo("Registration confirmed: Springfield Java Meetup");
        assertThat(emailBodyTo(attendee)).isEqualTo(CONFIRMED_BODY
                + "Start: Fri 20 Nov 2026, 18:00 UTC. Venue: Halifax Central Library. Type: General.");
    }

    // 14:00 UTC on the day Halifax moves to daylight time is 11:00 ADT, where a fixed -4 offset would show 10:00
    @Test
    void confirmationEmailShowsEventLocalTime_NTF12() throws Exception {
        String attendee = uniqueAttendee();
        Map<String, Object> payload = payload("RegistrationConfirmed", UUID.randomUUID());
        payload.put("attendeeEmail", attendee);
        payload.put("startsAt", "2026-03-08T14:00:00Z");
        payload.put("timezone", "America/Halifax");
        payload.put("venueName", "Halifax Central Library");
        payload.put("registrationTypeName", "General");

        consumer.consumeRegistrationMessage(objectMapper.writeValueAsString(payload));

        assertThat(emailBodyTo(attendee)).isEqualTo(CONFIRMED_BODY
                + "Start: Sun 8 Mar 2026, 11:00 ADT. Venue: Halifax Central Library. Type: General.");
    }

    @Test
    void logRowKeepsNoEmailBody_NTF17() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(registrationMessage("RegistrationConfirmed", registrationId));

        assertThat(jdbcTemplate.queryForList("SELECT * FROM notification_log WHERE source_id = ?",
                registrationId))
                .singleElement()
                .satisfies(row -> assertThat(row.values())
                        .noneMatch(value -> String.valueOf(value).contains(CONFIRMED_BODY.strip())));
    }

    @Test
    void notificationLogOlderThanRetentionIsDeleted_NTF17() {
        UUID expired = insertLogRow(NOW.minus(RETENTION).minusSeconds(1));
        UUID kept = insertLogRow(NOW.minus(RETENTION));

        notificationService.deleteExpiredLogs();

        assertThat(notificationLogRepository.existsById(expired)).isFalse();
        assertThat(notificationLogRepository.existsById(kept)).isTrue();
    }

    @Test
    void recordsCancelledNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "ATTENDEE"));

        NotificationLog notification = notificationLogRepository
                .findBySourceIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CANCELLED)
                .orElseThrow();
        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(notification.getRenderedSubject()).isEqualTo("Registration cancelled: Springfield Java Meetup");
    }

    @Test
    void recordsEventCancelledNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "EVENT_CANCELLED"));

        NotificationLog notification = notificationLogRepository
                .findBySourceIdAndNotificationType(registrationId, NotificationType.EVENT_CANCELLED)
                .orElseThrow();
        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(notification.getRenderedSubject()).isEqualTo("Event cancelled: Springfield Java Meetup");
        assertThat(notificationLogRepository.findBySourceIdAndNotificationType(
                registrationId, NotificationType.REGISTRATION_CANCELLED)).isEmpty();
    }

    @Test
    void attendeeAndEventCancellationAreDedupedSeparately() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "ATTENDEE"));
        consumer.consumeRegistrationMessage(cancelledMessage(registrationId, "EVENT_CANCELLED"));

        assertThat(notificationLogRepository.findAll())
                .filteredOn(notification -> notification.getSourceId().equals(registrationId))
                .extracting(NotificationLog::getNotificationType)
                .containsExactlyInAnyOrder(NotificationType.REGISTRATION_CANCELLED, NotificationType.EVENT_CANCELLED);
    }

    @Test
    void rejectsCancellationWithoutKnownReason() throws Exception {
        UUID registrationId = UUID.randomUUID();
        String organizerCancelled = cancelledMessage(registrationId, "ORGANIZER");

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(organizerCancelled))
                .isInstanceOf(JacksonException.class)
                .hasMessageContaining("ORGANIZER");
        assertThat(notificationLogRepository.findAll())
                .noneMatch(notification -> notification.getSourceId().equals(registrationId));
    }

    @Test
    void rejectsCancellationWithoutReason() throws Exception {
        UUID registrationId = UUID.randomUUID();

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(
                registrationMessage("RegistrationCancelled", registrationId)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(notificationLogRepository.findAll())
                .noneMatch(notification -> notification.getSourceId().equals(registrationId));
    }

    @Test
    void recordsCheckInConfirmationNotification() throws Exception {
        UUID registrationId = UUID.randomUUID();

        consumer.consumeRegistrationMessage(registrationMessage("CheckInCompleted", registrationId));

        NotificationLog notification = notificationLogRepository
                .findBySourceIdAndNotificationType(registrationId, NotificationType.CHECK_IN_CONFIRMATION)
                .orElseThrow();
        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(notification.getRenderedSubject()).isEqualTo("Checked in: Springfield Java Meetup");
    }

    @Test
    void duplicateMessageCreatesOneNotificationLog() throws Exception {
        UUID registrationId = UUID.randomUUID();
        String payload = registrationMessage("RegistrationConfirmed", registrationId);

        consumer.consumeRegistrationMessage(payload);
        consumer.consumeRegistrationMessage(payload);

        assertThat(notificationLogRepository.findAll())
                .filteredOn(notification -> notification.getSourceId().equals(registrationId))
                .singleElement()
                .extracting(NotificationLog::getNotificationType)
                .isEqualTo(NotificationType.REGISTRATION_CONFIRMED);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidMessages")
    void rejectsUnknownTypeAndMissingRequiredFields(String change,
                                                    Consumer<Map<String, Object>> edit,
                                                    Class<? extends Exception> rejection,
                                                    String reason) throws Exception {
        UUID registrationId = UUID.randomUUID();
        Map<String, Object> payload = payload("RegistrationConfirmed", registrationId);
        edit.accept(payload);

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(objectMapper.writeValueAsString(payload)))
                .isInstanceOf(rejection)
                .hasMessageContaining(reason);
        assertThat(notificationLogRepository.findAll())
                .noneMatch(notification -> notification.getSourceId().equals(registrationId));
    }

    static Stream<Arguments> invalidMessages() {
        Consumer<Map<String, Object>> unknownType = payload -> payload.put("eventType", "EventReminder");
        return Stream.of(
                Arguments.of("unknown type", unknownType, JacksonException.class, "EventReminder"),
                missing("eventType"),
                missing("registrationId"),
                missing("eventId"),
                missing("eventTitle"),
                missing("attendeeEmail"),
                missing("startsAt"),
                missing("timezone"));
    }

    private static Arguments missing(String field) {
        Consumer<Map<String, Object>> remove = payload -> payload.remove(field);
        return Arguments.of("no " + field, remove, ConstraintViolationException.class, field + ": must not be");
    }

    @Test
    void logsNeverContainTheRecipientEmail(CapturedOutput output) throws Exception {
        consumer.consumeRegistrationMessage(registrationMessage("RegistrationConfirmed", UUID.randomUUID()));

        assertThat(output.getAll()).contains("action=create_notification_log").contains("status=SENT")
                .doesNotContain("attendee@example.com");
    }

    @Test
    void emailIsSentFromTheConfiguredAddress_NTF16() throws Exception {
        String attendee = "from-check-" + UUID.randomUUID() + "@example.com";
        Map<String, Object> payload = payload("RegistrationConfirmed", UUID.randomUUID());
        payload.put("attendeeEmail", attendee);

        consumer.consumeRegistrationMessage(objectMapper.writeValueAsString(payload));

        assertThat(emailsTo(attendee)).singleElement()
                .satisfies(message -> assertThat(message.path("From").path("Address").asString())
                        .isEqualTo(CONFIGURED_FROM));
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

    private static String uniqueToken() {
        return "token-" + UUID.randomUUID();
    }

    private String accountMessage(UUID tokenId, String email, String token) {
        return objectMapper.writeValueAsString(accountPayload(tokenId, email, token));
    }

    private static Map<String, Object> accountPayload(UUID tokenId, String email, String token) {
        return accountPayload("AccountVerificationRequested", tokenId, email, token);
    }

    private static Map<String, Object> accountPayload(String eventType, UUID tokenId, String email, String token) {
        return new HashMap<>(Map.of(
                "eventType", eventType,
                "tokenId", tokenId,
                "email", email,
                "token", token));
    }

    private static String uniqueAttendee() {
        return "attendee-" + UUID.randomUUID() + "@example.com";
    }

    private UUID insertLogRow(Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO notification_log "
                        + "(id, source_id, event_id, recipient_email, notification_type, status, created_at) "
                        + "VALUES (?, ?, ?, 'old@example.com', 'REGISTRATION_CONFIRMED', 'SENT', ?)",
                id, UUID.randomUUID(), UUID.randomUUID(), Timestamp.from(createdAt));
        return id;
    }

    private JsonNode emailsTo(String attendee) throws Exception {
        URI search = MailpitTestcontainersConfiguration.api("/api/v1/search?query="
                + URLEncoder.encode("to:\"" + attendee + "\"", StandardCharsets.UTF_8));
        return objectMapper.readTree(get(search)).path("messages");
    }

    // The plain text body of the one email Mailpit holds for the attendee
    private String emailBodyTo(String attendee) throws Exception {
        JsonNode emails = emailsTo(attendee);
        assertThat(emails).hasSize(1);
        URI message = MailpitTestcontainersConfiguration.api("/api/v1/message/" + emails.get(0).path("ID").asString());
        return objectMapper.readTree(get(message)).path("Text").asString().strip();
    }

    private static String get(URI uri) throws Exception {
        return HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString()).body();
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
                "startsAt", "2026-11-20T18:00:00Z",
                "timezone", "UTC",
                "attendeeEmail", "attendee@example.com"
        ));
    }
}
