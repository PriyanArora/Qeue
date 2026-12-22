package io.github.priyanarora.qeue.notificationworker;

import io.github.priyanarora.qeue.notificationworker.config.NotificationRabbitConfig;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationDeliveryFailedException;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationLog;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationLogRepository;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationStatus;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationType;
import io.github.priyanarora.qeue.notificationworker.notification.RegistrationNotificationConsumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=true")
@Import({TestcontainersConfiguration.class, RabbitTestcontainersConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class NotificationRetryIntegrationTests {
    // The test config sets the delays to 100ms, 200ms and 400ms
    private static final int ATTEMPTS = 1 + 3;
    private static final long PARK_TIMEOUT_MILLIS = 10_000;
    private static final String DEFAULT_EXCHANGE = "";
    private static final String ACCOUNT_EXCHANGE = "qeue.accounts";
    private static final String REQUEST_ID_HEADER = "X-Request-ID";

    @MockitoBean
    private JavaMailSender mailSender;

    @Autowired
    private RegistrationNotificationConsumer consumer;

    @Autowired
    private NotificationLogRepository notificationLogRepository;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitListenerEndpointRegistry listenerRegistry;

    @Autowired
    private RabbitProperties rabbitProperties;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void emptyDeadLetterQueue() {
        amqpAdmin.purgeQueue(NotificationRabbitConfig.DEAD_LETTER_QUEUE, false);
        amqpAdmin.purgeQueue(NotificationRabbitConfig.ACCOUNT_DEAD_LETTER_QUEUE, false);
    }

    @Test
    void transientFailureRetriesThenParks_OUT10() {
        UUID registrationId = UUID.randomUUID();
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(SimpleMailMessage.class));

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, confirmedMessage(registrationId));

        Message parked = rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE, PARK_TIMEOUT_MILLIS);
        assertThat(parked).isNotNull();
        verify(mailSender, times(ATTEMPTS)).send(any(SimpleMailMessage.class));
        assertThat(confirmedLog(registrationId).getStatus()).isEqualTo(NotificationStatus.FAILED);
    }

    @Test
    void retryLogCarriesRequestId_OBS2(CapturedOutput output) {
        String requestId = "req-" + UUID.randomUUID();
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(SimpleMailMessage.class));

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, confirmedMessage(UUID.randomUUID()),
                requestId);

        assertThat(rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE, PARK_TIMEOUT_MILLIS)).isNotNull();
        assertThat(output.getAll().lines().filter(line -> line.contains(requestIdField(requestId))))
                .anyMatch(line -> line.contains("action=retry_message"))
                .anyMatch(line -> line.contains("action=park_message"));
    }

    @Test
    void exhaustedRetryLogHasNoPayload_OBS6(CapturedOutput output) {
        UUID registrationId = UUID.randomUUID();
        String email = "obs6-" + registrationId + "@example.com";
        Map<String, Object> payload = new HashMap<>(confirmedFields(registrationId));
        payload.put("attendeeEmail", email);
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(SimpleMailMessage.class));

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, objectMapper.writeValueAsString(payload));

        assertThat(rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE, PARK_TIMEOUT_MILLIS)).isNotNull();
        assertThat(output.getAll()).contains("action=park_message")
                .doesNotContainIgnoringCase(email)
                .doesNotContain("eventTitle");
    }

    @Test
    void requestIdFromTheMessageHeaderTagsLogsAndIsClearedAfterwards(CapturedOutput output) {
        String requestId = "req-" + UUID.randomUUID();
        UUID taggedId = UUID.randomUUID();
        UUID untaggedId = UUID.randomUUID();

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, confirmedMessage(taggedId), requestId);
        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, confirmedMessage(untaggedId));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(confirmedLog(untaggedId).getStatus()).isEqualTo(NotificationStatus.SENT));
        assertThat(output.getAll().lines().filter(line -> line.contains("action=create_notification_log")))
                .anyMatch(line -> line.contains(taggedId.toString()) && line.contains(requestIdField(requestId)))
                .anyMatch(line -> line.contains(untaggedId.toString()) && !line.contains("\"requestId\""));
    }

    @Test
    void failedEmailIsResentOnReplayAndEndsSent_NTF8() {
        UUID registrationId = UUID.randomUUID();
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(SimpleMailMessage.class));
        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, confirmedMessage(registrationId));
        Message parked = rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE, PARK_TIMEOUT_MILLIS);
        assertThat(parked).isNotNull();
        assertThat(confirmedLog(registrationId).getStatus()).isEqualTo(NotificationStatus.FAILED);

        // SMTP is back, and the operator moves the parked message to its queue as the shovel does
        doNothing().when(mailSender).send(any(SimpleMailMessage.class));
        rabbitTemplate.send(DEFAULT_EXCHANGE, NotificationRabbitConfig.NOTIFICATION_QUEUE, parked);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(confirmedLog(registrationId).getStatus()).isEqualTo(NotificationStatus.SENT));
        assertThat(notificationLogRepository.findAll())
                .filteredOn(notification -> notification.getSourceId().equals(registrationId))
                .hasSize(1);
        assertThat(rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

    @ParameterizedTest
    @MethodSource("brokerRoutes")
    void cancelledAndCheckInMessagesReachTheWorkerThroughTheBroker_NTF1(String routingKey, String eventType,
                                                                        String reason, NotificationType expected) {
        UUID registrationId = UUID.randomUUID();
        Map<String, Object> payload = new HashMap<>(confirmedFields(registrationId));
        payload.put("eventType", eventType);
        Optional.ofNullable(reason).ifPresent(value -> payload.put("reason", value));

        publish(routingKey, objectMapper.writeValueAsString(payload));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(notificationLogRepository.findBySourceIdAndNotificationType(registrationId, expected))
                        .get().extracting(NotificationLog::getStatus).isEqualTo(NotificationStatus.SENT));
    }

    static Stream<Arguments> brokerRoutes() {
        return Stream.of(
                Arguments.of(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, "RegistrationConfirmed",
                        null, NotificationType.REGISTRATION_CONFIRMED),
                Arguments.of(NotificationRabbitConfig.REGISTRATION_CANCELLED_ROUTING_KEY, "RegistrationCancelled",
                        "EVENT_CANCELLED", NotificationType.EVENT_CANCELLED),
                Arguments.of(NotificationRabbitConfig.CHECK_IN_COMPLETED_ROUTING_KEY, "CheckInCompleted",
                        null, NotificationType.CHECK_IN_CONFIRMATION));
    }

    @Test
    void listenerRetriesFailedSendInsteadOfDeadLettering() {
        UUID registrationId = UUID.randomUUID();
        doThrow(new MailSendException("SMTP down")).doNothing().when(mailSender).send(any(SimpleMailMessage.class));

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, confirmedMessage(registrationId));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(notificationLogRepository
                        .findBySourceIdAndNotificationType(
                                registrationId, NotificationType.REGISTRATION_CONFIRMED))
                        .get()
                        .extracting(NotificationLog::getStatus)
                        .isEqualTo(NotificationStatus.SENT));
        assertThat(rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

    @Test
    void duplicateOfSentMessageSendsOneEmail() {
        UUID registrationId = UUID.randomUUID();
        String payload = confirmedMessage(registrationId);

        consumer.consumeRegistrationMessage(payload);
        consumer.consumeRegistrationMessage(payload);

        assertThat(confirmedLog(registrationId).getStatus()).isEqualTo(NotificationStatus.SENT);
        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void failedSendLogNeverContainsTheRecipientEmail(CapturedOutput output) {
        // SMTP servers echo the rejected address back in the error text, sometimes in another case.
        doThrow(new MailSendException("550 5.1.1 <ATTENDEE@Example.COM>: Recipient address rejected"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(confirmedMessage(UUID.randomUUID())))
                .isInstanceOf(NotificationDeliveryFailedException.class);

        assertThat(output.getAll()).contains("action=send_smtp").doesNotContainIgnoringCase("attendee@example.com");
    }

    @Test
    void messageMissingRequiredFieldEndsInDeadLetterQueueWithoutRetries() {
        UUID registrationId = UUID.randomUUID();
        Map<String, Object> payload = new HashMap<>(confirmedFields(registrationId));
        payload.remove("attendeeEmail");
        String json = objectMapper.writeValueAsString(payload);

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, json);

        assertParkedOnFirstFailure(json);
        assertThat(notificationLogRepository.findBySourceIdAndNotificationType(
                registrationId, NotificationType.REGISTRATION_CONFIRMED)).isEmpty();
    }

    @Test
    void unknownEventTypeIsParkedWithoutRetry_OUT17() {
        UUID registrationId = UUID.randomUUID();
        Map<String, Object> payload = new HashMap<>(confirmedFields(registrationId));
        payload.put("eventType", "EventReminder");
        String json = objectMapper.writeValueAsString(payload);

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, json);

        assertParkedOnFirstFailure(json);
        assertThat(notificationLogRepository.findAll())
                .noneMatch(notification -> notification.getSourceId().equals(registrationId));
    }

    @Test
    void nullBodyIsParkedWithoutRetry_NTF4() {
        String json = "null";

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, json);

        assertParkedOnFirstFailure(json);
    }

    @Test
    void unknownTimezoneIsParkedWithoutRetry_NTF4() {
        UUID registrationId = UUID.randomUUID();
        Map<String, Object> payload = new HashMap<>(confirmedFields(registrationId));
        payload.put("timezone", "Mars/Olympus");
        String json = objectMapper.writeValueAsString(payload);

        publish(NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, json);

        assertParkedOnFirstFailure(json);
        assertThat(notificationLogRepository.findAll())
                .noneMatch(notification -> notification.getSourceId().equals(registrationId));
    }

    @Test
    void accountMessagesReachTheWorkerThroughTheBroker_NTF1() {
        UUID tokenId = UUID.randomUUID();

        publishAccount(NotificationRabbitConfig.ACCOUNT_VERIFICATION_ROUTING_KEY, accountMessage(tokenId));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(notificationLogRepository.findBySourceIdAndNotificationType(
                        tokenId, NotificationType.ACCOUNT_VERIFICATION))
                        .get().extracting(NotificationLog::getStatus).isEqualTo(NotificationStatus.SENT));
    }

    @Test
    void passwordResetReachesTheWorkerThroughTheBroker_NTF1() {
        UUID tokenId = UUID.randomUUID();
        Map<String, Object> payload = new HashMap<>(accountFields(tokenId));
        payload.put("eventType", "PasswordResetRequested");

        publishAccount("account.password-reset-requested.v1", objectMapper.writeValueAsString(payload));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(notificationLogRepository.findBySourceIdAndNotificationType(
                        tokenId, NotificationType.PASSWORD_RESET))
                        .get().extracting(NotificationLog::getStatus).isEqualTo(NotificationStatus.SENT));
    }

    @Test
    void accountMessageRetriesThenParks_OUT10() {
        UUID tokenId = UUID.randomUUID();
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(SimpleMailMessage.class));

        publishAccount(NotificationRabbitConfig.ACCOUNT_VERIFICATION_ROUTING_KEY, accountMessage(tokenId));

        assertThat(rabbitTemplate.receive(NotificationRabbitConfig.ACCOUNT_DEAD_LETTER_QUEUE, PARK_TIMEOUT_MILLIS))
                .isNotNull();
        verify(mailSender, times(ATTEMPTS)).send(any(SimpleMailMessage.class));
    }

    @Test
    void unknownAccountEventTypeIsParkedWithoutRetry_OUT17() {
        UUID tokenId = UUID.randomUUID();
        Map<String, Object> payload = new HashMap<>(accountFields(tokenId));
        payload.put("eventType", "PasswordChanged");
        String json = objectMapper.writeValueAsString(payload);

        publishAccount(NotificationRabbitConfig.ACCOUNT_VERIFICATION_ROUTING_KEY, json);

        assertParkedOnFirstFailure(json, NotificationRabbitConfig.ACCOUNT_QUEUE,
                NotificationRabbitConfig.ACCOUNT_DEAD_LETTER_QUEUE);
    }

    @Test
    void accountMessageMissingTokenIsParkedWithoutRetry_NTF4() {
        UUID tokenId = UUID.randomUUID();
        Map<String, Object> payload = new HashMap<>(accountFields(tokenId));
        payload.remove("token");
        String json = objectMapper.writeValueAsString(payload);

        publishAccount(NotificationRabbitConfig.ACCOUNT_VERIFICATION_ROUTING_KEY, json);

        assertParkedOnFirstFailure(json, NotificationRabbitConfig.ACCOUNT_QUEUE,
                NotificationRabbitConfig.ACCOUNT_DEAD_LETTER_QUEUE);
        assertThat(notificationLogRepository.findAll())
                .noneMatch(notification -> notification.getSourceId().equals(tokenId));
    }

    @Test
    void listenerRunsOneConsumer_OUT18() {
        // One container per queue, registration events and account events
        assertThat(listenerRegistry.getListenerContainers()).hasSize(2)
                .allSatisfy(container -> assertThat(container).isInstanceOfSatisfying(
                        SimpleMessageListenerContainer.class,
                        listener -> assertThat(listener.getActiveConsumerCount()).isEqualTo(1)));
        assertThat(rabbitProperties.getListener().getSimple().getConcurrency()).isEqualTo(1);
        assertThat(rabbitProperties.getListener().getSimple().getMaxConcurrency()).isEqualTo(1);
    }

    // One rejected death on the consumer queue and none on a delay queue means the first failure parked it
    private void assertParkedOnFirstFailure(String json) {
        assertParkedOnFirstFailure(json, NotificationRabbitConfig.NOTIFICATION_QUEUE,
                NotificationRabbitConfig.DEAD_LETTER_QUEUE);
    }

    private void assertParkedOnFirstFailure(String json, String queue, String deadLetterQueue) {
        Message parked = rabbitTemplate.receive(deadLetterQueue, PARK_TIMEOUT_MILLIS);
        assertThat(parked).isNotNull();
        assertThat(new String(parked.getBody(), StandardCharsets.UTF_8)).isEqualTo(json);
        assertThat(parked.getMessageProperties().getXDeathHeader()).singleElement()
                .satisfies(death -> assertThat(List.of(death.get("queue"), death.get("reason")))
                        .containsExactly(queue, "rejected"));
        verifyNoInteractions(mailSender);
    }

    private void publish(String routingKey, String json) {
        rabbitTemplate.convertAndSend(NotificationRabbitConfig.EXCHANGE, routingKey, json);
    }

    private void publishAccount(String routingKey, String json) {
        rabbitTemplate.convertAndSend(ACCOUNT_EXCHANGE, routingKey, json);
    }

    private void publish(String routingKey, String json, String requestId) {
        rabbitTemplate.convertAndSend(NotificationRabbitConfig.EXCHANGE, routingKey, json, message -> {
            message.getMessageProperties().setHeader(REQUEST_ID_HEADER, requestId);
            return message;
        });
    }

    private static String requestIdField(String requestId) {
        return "\"requestId\":\"" + requestId + "\"";
    }

    private NotificationLog confirmedLog(UUID registrationId) {
        return notificationLogRepository
                .findBySourceIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CONFIRMED)
                .orElseThrow();
    }

    private String accountMessage(UUID tokenId) {
        return objectMapper.writeValueAsString(accountFields(tokenId));
    }

    private static Map<String, Object> accountFields(UUID tokenId) {
        return Map.of(
                "eventType", "AccountVerificationRequested",
                "tokenId", tokenId,
                "email", "new-user@example.com",
                "token", "token-" + tokenId);
    }

    private String confirmedMessage(UUID registrationId) {
        return objectMapper.writeValueAsString(confirmedFields(registrationId));
    }

    private static Map<String, Object> confirmedFields(UUID registrationId) {
        return Map.of(
                "eventType", "RegistrationConfirmed",
                "registrationId", registrationId,
                "eventId", UUID.randomUUID(),
                "eventTitle", "Springfield Java Meetup",
                "startsAt", "2026-11-20T18:00:00Z",
                "timezone", "UTC",
                "attendeeEmail", "attendee@example.com"
        );
    }
}
