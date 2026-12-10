package com.pm.registrationservice.messaging;

import com.pm.registrationservice.config.RegistrationRabbitConfig;
import com.pm.registrationservice.service.EventInventoryMessage;
import com.pm.registrationservice.service.InventoryProjectionService;
import com.pm.registrationservice.web.RequestIdFilter;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;

/** Parses and validates an event-service message once, then hands it to the projection; each handler owns its transaction. */
@Component
public class EventInventoryConsumer {
    private final InventoryProjectionService projection;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    public EventInventoryConsumer(InventoryProjectionService projection, ObjectMapper objectMapper, Validator validator) {
        this.projection = projection;
        this.objectMapper = objectMapper;
        this.validator = validator;
    }

    @RabbitListener(queues = RegistrationRabbitConfig.INVENTORY_QUEUE)
    public void consumeEventMessage(String payloadJson,
                                    @Header(name = RequestIdFilter.HEADER, required = false) String requestId) {
        // The request that caused the message tags every log line and any outbox row written here (OUT-7).
        try (MDC.MDCCloseable ignored = MDC.putCloseable(RequestIdFilter.MDC_KEY, requestId)) {
            EventInventoryMessage message = objectMapper.readValue(payloadJson, EventInventoryMessage.class);
            // A JSON null body makes validate throw IllegalArgumentException, which is parked too
            Set<ConstraintViolation<EventInventoryMessage>> violations = validator.validate(message);
            if (!violations.isEmpty()) {
                throw new ConstraintViolationException(violations);
            }

            switch (message.eventType()) {
                case EVENT_PUBLISHED -> projection.handlePublished(message);
                case EVENT_CANCELLED -> projection.handleCancelled(message);
                case SURVEY_PUBLISHED -> projection.handleSurveyPublished(message);
            }
        }
    }
}
