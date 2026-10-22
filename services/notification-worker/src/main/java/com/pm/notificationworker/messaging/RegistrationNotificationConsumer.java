package com.pm.notificationworker.messaging;

import com.pm.notificationworker.config.NotificationRabbitConfig;
import com.pm.notificationworker.service.NotificationService;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class RegistrationNotificationConsumer {
    private static final String REQUEST_ID_HEADER = "X-Request-ID";

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    public RegistrationNotificationConsumer(ObjectMapper objectMapper,
                                            NotificationService notificationService) {
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
    }

    @RabbitListener(queues = NotificationRabbitConfig.NOTIFICATION_QUEUE)
    public void consumeRegistrationMessage(String payloadJson,
                                           @Header(name = REQUEST_ID_HEADER, required = false) String requestId) {
        // The request that caused the message tags every log line of its handling (OUT-7).
        try (MDC.MDCCloseable ignored = MDC.putCloseable("requestId", requestId)) {
            notificationService.handleRegistrationMessage(readMessage(payloadJson));
        }
    }

    private RegistrationNotificationMessage readMessage(String payloadJson) {
        try {
            return objectMapper.readValue(payloadJson, RegistrationNotificationMessage.class);
        } catch (JacksonException ex) {
            throw new IllegalArgumentException("Unable to read registration notification message", ex);
        }
    }
}
