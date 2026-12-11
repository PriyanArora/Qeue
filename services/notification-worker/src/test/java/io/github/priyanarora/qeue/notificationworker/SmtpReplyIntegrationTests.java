package io.github.priyanarora.qeue.notificationworker;

import io.github.priyanarora.qeue.notificationworker.config.NotificationRabbitConfig;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationLog;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationLogRepository;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationStatus;
import io.github.priyanarora.qeue.notificationworker.notification.NotificationType;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=true",
        // Long enough to turn chaos off between two attempts
        "qeue.rabbitmq.retry-delays=500ms,1s,2s"
})
@Import({TestcontainersConfiguration.class, RabbitTestcontainersConfiguration.class,
        MailpitTestcontainersConfiguration.class})
class SmtpReplyIntegrationTests {
    private static final List<String> DELAY_QUEUES = List.of(
            NotificationRabbitConfig.NOTIFICATION_QUEUE + ".retry.500",
            NotificationRabbitConfig.NOTIFICATION_QUEUE + ".retry.1000",
            NotificationRabbitConfig.NOTIFICATION_QUEUE + ".retry.2000");
    // Longer than every delay together, so a retry would have happened
    private static final Duration RETRY_BUDGET = Duration.ofMillis(4_000);
    private static final String NO_CHAOS = "{}";

    @MockitoSpyBean
    private JavaMailSender mailSender;

    @Autowired
    private NotificationLogRepository notificationLogRepository;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private ObjectMapper objectMapper;

    @AfterEach
    void chaosOff() throws Exception {
        setChaos(NO_CHAOS);
    }

    @Test
    void permanentSmtpRejectionIsNotRetried_NTF7() throws Exception {
        UUID registrationId = UUID.randomUUID();
        setChaos(recipientReply(550));

        publishConfirmed(registrationId);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(confirmedLog(registrationId)).extracting(NotificationLog::getStatus)
                        .isEqualTo(NotificationStatus.REJECTED));
        await().during(RETRY_BUDGET).atMost(RETRY_BUDGET.plusSeconds(1)).untilAsserted(() ->
                verify(mailSender, times(1)).send(any(SimpleMailMessage.class)));
        assertThat(rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
        assertThat(DELAY_QUEUES).allSatisfy(queue ->
                assertThat(amqpAdmin.getQueueInfo(queue).getMessageCount()).isZero());
    }

    @Test
    void temporarySmtpRejectionIsRetried_NTF7() throws Exception {
        UUID registrationId = UUID.randomUUID();
        setChaos(recipientReply(451));

        publishConfirmed(registrationId);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                verify(mailSender, atLeast(2)).send(any(SimpleMailMessage.class)));
        assertThat(confirmedLog(registrationId)).extracting(NotificationLog::getStatus)
                .isEqualTo(NotificationStatus.FAILED);

        setChaos(NO_CHAOS);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(confirmedLog(registrationId)).extracting(NotificationLog::getStatus)
                        .isEqualTo(NotificationStatus.SENT));
        assertThat(rabbitTemplate.receive(NotificationRabbitConfig.DEAD_LETTER_QUEUE)).isNull();
    }

    // Mailpit answers every RCPT TO with this reply code
    private static String recipientReply(int code) {
        return "{\"Recipient\":{\"ErrorCode\":" + code + ",\"Probability\":100}}";
    }

    private static void setChaos(String triggers) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(MailpitTestcontainersConfiguration.api("/api/v1/chaos"))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(triggers))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    private void publishConfirmed(UUID registrationId) {
        rabbitTemplate.convertAndSend(NotificationRabbitConfig.EXCHANGE,
                NotificationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY,
                objectMapper.writeValueAsString(Map.of(
                        "eventType", "RegistrationConfirmed",
                        "registrationId", registrationId,
                        "eventId", UUID.randomUUID(),
                        "eventTitle", "Springfield Java Meetup",
                        "startsAt", "2026-11-20T18:00:00Z",
                        "timezone", "UTC",
                        "attendeeEmail", "attendee@example.com")));
    }

    private NotificationLog confirmedLog(UUID registrationId) {
        return notificationLogRepository
                .findByRegistrationIdAndNotificationType(registrationId, NotificationType.REGISTRATION_CONFIRMED)
                .orElseThrow();
    }
}
