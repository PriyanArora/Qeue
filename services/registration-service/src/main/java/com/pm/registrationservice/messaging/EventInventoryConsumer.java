package com.pm.registrationservice.messaging;

import com.pm.registrationservice.config.RegistrationRabbitConfig;
import com.pm.registrationservice.service.InventoryProjectionService;
import com.pm.registrationservice.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Parses an event-service message and hands it to the projection; each handler owns its transaction. */
@Component
public class EventInventoryConsumer {
    private final InventoryProjectionService projection;
    private final ObjectMapper objectMapper;

    public EventInventoryConsumer(InventoryProjectionService projection, ObjectMapper objectMapper) {
        this.projection = projection;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(queues = RegistrationRabbitConfig.INVENTORY_QUEUE)
    public void consumeEventMessage(String payloadJson,
                                    @Header(name = RequestIdFilter.HEADER, required = false) String requestId) {
        // The request that caused the message tags every log line and any outbox row written here (OUT-7).
        try (MDC.MDCCloseable ignored = MDC.putCloseable(RequestIdFilter.MDC_KEY, requestId)) {
            EventInventoryMessage message = readMessage(payloadJson);
            if (message.eventId() == null) {
                throw new IllegalArgumentException("Event inventory message requires eventId");
            }

            switch (message.eventType()) {
                case "EventPublished" -> projection.handlePublished(message);
                case "EventCancelled" -> projection.handleCancelled(message);
                case "SurveyPublished" -> projection.handleSurveyPublished(message);
                default -> throw new IllegalArgumentException("Unsupported event inventory message type " + message.eventType());
            }
        }
    }

    private EventInventoryMessage readMessage(String payloadJson) {
        try {
            return objectMapper.readValue(payloadJson, EventInventoryMessage.class);
        } catch (JacksonException ex) {
            throw new IllegalArgumentException("Unable to read event inventory message", ex);
        }
    }
}
