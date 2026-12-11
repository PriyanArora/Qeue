package io.github.priyanarora.qeue.notificationworker.notification;

import io.github.priyanarora.qeue.notificationworker.config.NotificationRabbitConfig;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;

@Component
public class RegistrationNotificationConsumer {
    private static final String REQUEST_ID_HEADER = "X-Request-ID";
    private static final String REQUEST_ID_MDC_KEY = "requestId";

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;
    private final Validator validator;

    public RegistrationNotificationConsumer(ObjectMapper objectMapper,
                                            NotificationService notificationService,
                                            Validator validator) {
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
        this.validator = validator;
    }

    @RabbitListener(queues = NotificationRabbitConfig.NOTIFICATION_QUEUE, errorHandler = "notificationRetry")
    public void consumeRegistrationMessage(String payloadJson,
                                           @Header(name = REQUEST_ID_HEADER, required = false) String requestId) {
        // The request that caused the message tags every log line of its handling
        try (MDC.MDCCloseable ignored = MDC.putCloseable(REQUEST_ID_MDC_KEY, requestId)) {
            RegistrationNotificationMessage message =
                    objectMapper.readValue(payloadJson, RegistrationNotificationMessage.class);
            // A JSON null body makes validate throw IllegalArgumentException, which is parked too
            Set<ConstraintViolation<RegistrationNotificationMessage>> violations = validator.validate(message);

            if (!violations.isEmpty()) {
                throw new ConstraintViolationException(violations);
            }

            notificationService.handleRegistrationMessage(message);
        }
    }
}
