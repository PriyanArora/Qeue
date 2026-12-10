package io.github.priyanarora.qeue.registrationservice.outbox;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.web.RequestIdFilter;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** The one writer of registration outbox rows; callers run it inside their own transaction. */
@Component
public class RegistrationOutbox {
    private final RegistrationOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    RegistrationOutbox(RegistrationOutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    /** {@code reason} is ATTENDEE or EVENT_CANCELLED on RegistrationCancelled, null otherwise (CAP-14, CXL-8). */
    public void add(Registration registration, EventInventory inventory, String eventType, String routingKey, String reason) {
        RegistrationOutboxMessage message = new RegistrationOutboxMessage();
        message.setAggregateId(registration.getId());
        message.setEventType(eventType);
        message.setRoutingKey(routingKey);
        message.setPayloadJson(toPayloadJson(registration, inventory, eventType, reason));
        message.setStatus(OutboxStatus.PENDING);
        message.setCreatedAt(Instant.now());
        message.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));
        outboxRepository.save(message);
    }

    private String toPayloadJson(Registration registration, EventInventory inventory, String eventType, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventType", eventType);
        payload.put("registrationId", registration.getId());
        payload.put("eventId", registration.getEventId());
        payload.put("eventTitle", inventory.getTitle());
        payload.put("startsAt", inventory.getStartsAt());
        payload.put("venueName", inventory.getVenueName());
        payload.put("attendeeEmail", registration.getAttendeeEmail());
        payload.put("registrationTypeName", registration.getRegistrationTypeNameSnapshot());
        if (registration.getCancelledAt() != null) {
            payload.put("cancelledAt", registration.getCancelledAt());
        }
        if (reason != null) {
            payload.put("reason", reason);
        }
        if (registration.getCheckedInAt() != null) {
            payload.put("checkedInAt", registration.getCheckedInAt());
        }
        return objectMapper.writeValueAsString(payload);
    }
}
