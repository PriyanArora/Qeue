package io.github.priyanarora.qeue.notificationworker.notification;

import io.github.priyanarora.qeue.notificationworker.config.NotificationRabbitConfig;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;

@Component
public class AccountNotificationConsumer {
    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;
    private final Validator validator;

    public AccountNotificationConsumer(ObjectMapper objectMapper,
                                       NotificationService notificationService,
                                       Validator validator) {
        this.objectMapper = objectMapper;
        this.notificationService = notificationService;
        this.validator = validator;
    }

    @RabbitListener(queues = NotificationRabbitConfig.ACCOUNT_QUEUE, errorHandler = "accountRetry")
    public void consumeAccountMessage(String payloadJson) {
        AccountNotificationMessage message = objectMapper.readValue(payloadJson, AccountNotificationMessage.class);
        // A JSON null body makes validate throw IllegalArgumentException, which is parked too
        Set<ConstraintViolation<AccountNotificationMessage>> violations = validator.validate(message);

        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        notificationService.handleAccountMessage(message);
    }
}
