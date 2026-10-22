package com.pm.notificationworker;

import com.pm.notificationworker.config.NotificationRabbitConfig;
import com.pm.notificationworker.exception.NotificationDeliveryFailedException;
import com.pm.notificationworker.messaging.RegistrationNotificationConsumer;
import com.pm.notificationworker.model.NotificationLog;
import com.pm.notificationworker.model.NotificationStatus;
import com.pm.notificationworker.model.NotificationType;
import com.pm.notificationworker.repository.NotificationLogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=true",
        "qeue.notification.mailhog-enabled=true",
        // Same 5 attempts as production, without waiting 15 s for the backoff.
        "spring.rabbitmq.listener.simple.retry.initial-interval=100ms"
})
@Import({TestcontainersConfiguration.class, NotificationRetryIntegrationTests.RabbitConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class NotificationRetryIntegrationTests {

    @TestConfiguration(proxyBeanMethods = false)
    static class RabbitConfiguration {
        @Bean
        @ServiceConnection
        RabbitMQContainer rabbit() {
            return new RabbitMQContainer("rabbitmq:3.13-management-alpine");
        }
    }

    @MockitoBean
    private JavaMailSender mailSender;

    @Autowired
    private RegistrationNotificationConsumer consumer;

    @Autowired
    private NotificationLogRepository notificationLogRepository;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void failedEmailIsResentOnReplayAndEndsSent() throws Exception {
        UUID registrationId = UUID.randomUUID();
        String payload = confirmedMessage(registrationId);
        doThrow(new MailSendException("SMTP down")).doNothing().when(mailSender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(payload, null))
                .isInstanceOf(NotificationDeliveryFailedException.class);
        assertThat(confirmedLog(registrationId).getStatus()).isEqualTo(NotificationStatus.FAILED);

        consumer.consumeRegistrationMessage(payload, null);

        assertThat(confirmedLog(registrationId).getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(notificationLogRepository.findAll())
                .filteredOn(log -> log.getRegistrationId().equals(registrationId))
                .hasSize(1);
        verify(mailSender, times(2)).send(any(SimpleMailMessage.class));
    }

    @Test
    void listenerRetriesFailedSendInsteadOfDeadLettering() throws Exception {
        UUID registrationId = UUID.randomUUID();
        doThrow(new MailSendException("SMTP down")).doNothing().when(mailSender).send(any(SimpleMailMessage.class));

        rabbitTemplate.convertAndSend(
                NotificationRabbitConfig.EXCHANGE,
                NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY,
                confirmedMessage(registrationId));

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(notificationLogRepository
                        .findByRegistrationIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CONFIRMED))
                        .get()
                        .extracting(NotificationLog::getStatus)
                        .isEqualTo(NotificationStatus.SENT));
        assertThat(rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

    @Test
    void duplicateOfSentMessageSendsOneEmail() throws Exception {
        UUID registrationId = UUID.randomUUID();
        String payload = confirmedMessage(registrationId);

        consumer.consumeRegistrationMessage(payload, null);
        consumer.consumeRegistrationMessage(payload, null);

        assertThat(confirmedLog(registrationId).getStatus()).isEqualTo(NotificationStatus.SENT);
        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void failedSendLogNeverContainsTheRecipientEmail(CapturedOutput output) throws Exception {
        // SMTP servers echo the rejected address back in the error text, sometimes in another case.
        doThrow(new MailSendException("550 5.1.1 <ATTENDEE@Example.COM>: Recipient address rejected"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> consumer.consumeRegistrationMessage(confirmedMessage(UUID.randomUUID()), null))
                .isInstanceOf(NotificationDeliveryFailedException.class);

        assertThat(output.getAll()).contains("action=send_mailhog").doesNotContainIgnoringCase("attendee@example.com");
    }

    @Test
    void messageMissingRequiredFieldEndsInDeadLetterQueue() throws Exception {
        UUID registrationId = UUID.randomUUID();
        ObjectNode payload = (ObjectNode) objectMapper.readTree(confirmedMessage(registrationId));
        payload.remove("attendeeEmail");

        rabbitTemplate.convertAndSend(
                NotificationRabbitConfig.EXCHANGE,
                NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY,
                objectMapper.writeValueAsString(payload));

        Message deadLettered = rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE, 15_000);
        assertThat(deadLettered).isNotNull();
        assertThat(new String(deadLettered.getBody(), StandardCharsets.UTF_8)).contains(registrationId.toString());
        assertThat(notificationLogRepository.findByRegistrationIdAndNotificationType(
                registrationId, NotificationType.REGISTRATION_CONFIRMED)).isEmpty();
    }

    private NotificationLog confirmedLog(UUID registrationId) {
        return notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CONFIRMED)
                .orElseThrow();
    }

    private String confirmedMessage(UUID registrationId) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "eventType", "RegistrationConfirmed",
                "registrationId", registrationId,
                "eventId", UUID.randomUUID(),
                "eventTitle", "Springfield Java Meetup",
                "attendeeId", UUID.randomUUID(),
                "attendeeEmail", "attendee@example.com",
                "status", "CONFIRMED",
                "createdAt", Instant.now()
        ));
    }
}
