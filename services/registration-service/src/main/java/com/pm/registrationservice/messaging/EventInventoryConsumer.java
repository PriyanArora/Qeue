package com.pm.registrationservice.messaging;

import com.pm.registrationservice.model.EventInventory;
import com.pm.registrationservice.model.EventStatus;
import com.pm.registrationservice.model.RegistrationTypeInventory;
import com.pm.registrationservice.repository.EventInventoryRepository;
import com.pm.registrationservice.repository.RegistrationTypeInventoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
public class EventInventoryConsumer {
    private static final Logger log = LoggerFactory.getLogger(EventInventoryConsumer.class);

    private final EventInventoryRepository inventoryRepository;
    private final RegistrationTypeInventoryRepository typeInventoryRepository;
    private final ObjectMapper objectMapper;

    public EventInventoryConsumer(EventInventoryRepository inventoryRepository,
                                  RegistrationTypeInventoryRepository typeInventoryRepository,
                                  ObjectMapper objectMapper) {
        this.inventoryRepository = inventoryRepository;
        this.typeInventoryRepository = typeInventoryRepository;
        this.objectMapper = objectMapper;
    }

    @RabbitListener(
            queues = "${qeue.rabbitmq.inventory-queue}",
            autoStartup = "${qeue.rabbitmq.listener-enabled:false}"
    )
    @Transactional
    public void consumeEventMessage(String payloadJson) {
        EventInventoryMessage message = readMessage(payloadJson);
        validateMessage(message);

        switch (message.eventType()) {
            case "EventPublished" -> handlePublished(message);
            case "EventCancelled" -> handleCancelled(message);
            default -> throw new IllegalArgumentException("Unsupported event inventory message type " + message.eventType());
        }
    }

    private EventInventoryMessage readMessage(String payloadJson) {
        try {
            return objectMapper.readValue(payloadJson, EventInventoryMessage.class);
        } catch (JacksonException ex) {
            throw new IllegalArgumentException("Unable to read event inventory message", ex);
        }
    }

    private void validateMessage(EventInventoryMessage message) {
        if (message.eventId() == null) {
            throw new IllegalArgumentException("Event inventory message requires eventId");
        }
        if (message.title() == null || message.title().isBlank()) {
            throw new IllegalArgumentException("Event inventory message requires title");
        }
        if (message.organizerId() == null) {
            throw new IllegalArgumentException("Event inventory message requires organizerId");
        }
        if (message.startsAt() == null) {
            throw new IllegalArgumentException("Event inventory message requires startsAt");
        }
        if (message.capacity() == null || message.capacity() < 1) {
            throw new IllegalArgumentException("Event inventory message requires positive capacity");
        }
    }

    private void handlePublished(EventInventoryMessage message) {
        EventInventory inventory = lockInventory(message);
        if (inventory.getEventStatus() == EventStatus.CANCELLED) {
            // CANCELLED is terminal: a late or replayed EventPublished must not reopen it (CAP-17).
            log.info("Ignored event inventory action=event_published reason=already_cancelled eventId={}", message.eventId());
            return;
        }
        projectInventory(inventory, message, EventStatus.PUBLISHED);
        upsertRegistrationTypes(message);
        log.info("Projected event inventory action=event_published eventId={}", message.eventId());
    }

    private void handleCancelled(EventInventoryMessage message) {
        projectInventory(lockInventory(message), message, EventStatus.CANCELLED);
        for (RegistrationTypeInventory typeInventory : typeInventoryRepository.findByEventIdForUpdate(message.eventId())) {
            typeInventory.setActive(false);
            typeInventoryRepository.save(typeInventory);
        }
        log.info("Projected event inventory action=event_cancelled eventId={}", message.eventId());
    }

    // Same lock order as register and cancel (CAP-2), so a message waits instead of failing on @Version.
    private EventInventory lockInventory(EventInventoryMessage message) {
        return inventoryRepository.findByEventIdForUpdate(message.eventId())
                .orElseGet(EventInventory::new);
    }

    private void projectInventory(EventInventory inventory, EventInventoryMessage message, EventStatus status) {
        boolean newInventory = inventory.getEventId() == null;

        inventory.setEventId(message.eventId());
        inventory.setOrganizerId(message.organizerId());
        inventory.setTitle(message.title());
        inventory.setStartsAt(message.startsAt());
        inventory.setVenueName(message.venueName());
        inventory.setTimezone(message.timezone());
        inventory.setCapacity(message.capacity());
        inventory.setConfirmedCount(newInventory ? 0 : inventory.getConfirmedCount());
        inventory.setEventStatus(status);

        inventoryRepository.save(inventory);
    }

    private void upsertRegistrationTypes(EventInventoryMessage message) {
        if (message.registrationTypes() == null) {
            return;
        }
        for (EventInventoryMessage.RegistrationTypeProjection projection : message.registrationTypes()) {
            if (projection.registrationTypeId() == null || projection.name() == null || projection.capacity() == null) {
                continue;
            }
            RegistrationTypeInventory inventory = typeInventoryRepository.findByRegistrationTypeIdForUpdate(projection.registrationTypeId())
                    .orElseGet(RegistrationTypeInventory::new);
            boolean newInventory = inventory.getRegistrationTypeId() == null;
            inventory.setRegistrationTypeId(projection.registrationTypeId());
            inventory.setEventId(message.eventId());
            inventory.setName(projection.name());
            inventory.setCapacity(projection.capacity());
            inventory.setConfirmedCount(newInventory ? 0 : inventory.getConfirmedCount());
            inventory.setActive(Boolean.TRUE.equals(projection.active()));
            typeInventoryRepository.save(inventory);
        }
    }
}
