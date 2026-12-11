package io.github.priyanarora.qeue.registrationservice.outbox;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.web.RequestIdFilter;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** The one writer of registration outbox rows, run inside the caller's transaction. */
@Component
public class RegistrationOutbox {
    private final RegistrationOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    RegistrationOutbox(RegistrationOutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    public void confirmed(Registration registration, EventInventory inventory) {
        save(registration, inventory, RegistrationMessage.CONFIRMED, null);
    }

    public void cancelled(Registration registration, EventInventory inventory, CancellationReason reason) {
        save(registration, inventory, RegistrationMessage.CANCELLED, reason);
    }

    public void checkedIn(Registration registration, EventInventory inventory) {
        save(registration, inventory, RegistrationMessage.CHECK_IN_COMPLETED, null);
    }

    // The reason is set only on RegistrationCancelled, so only cancelled can pass one
    private void save(Registration registration, EventInventory inventory, RegistrationMessage kind,
            CancellationReason reason) {
        RegistrationNotificationMessage payload = new RegistrationNotificationMessage(kind, registration.getId(),
                registration.getEventId(), inventory.getTitle(), inventory.getStartsAt(), inventory.getTimezone(),
                inventory.getVenueName(), registration.getRegistrationTypeNameSnapshot(),
                registration.getAttendeeEmail(), reason);
        RegistrationOutboxMessage message = new RegistrationOutboxMessage();
        message.setAggregateId(registration.getId());
        message.setEventType(kind.eventType());
        message.setRoutingKey(kind.routingKey());
        message.setPayloadJson(objectMapper.writeValueAsString(payload));
        message.setStatus(OutboxStatus.PENDING);
        message.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));
        outboxRepository.save(message);
    }
}
