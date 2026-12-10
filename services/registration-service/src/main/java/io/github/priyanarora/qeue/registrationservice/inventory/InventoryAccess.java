package io.github.priyanarora.qeue.registrationservice.inventory;

import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Inventory lookups and the organizer-owns-event check shared by the organizer-facing services. */
@Component
public class InventoryAccess {
    private final EventInventoryRepository inventoryRepository;

    InventoryAccess(EventInventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    public EventInventory find(UUID eventId) {
        return inventoryRepository.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Event inventory not found"));
    }

    public EventInventory findOwned(UUID organizerId, UUID eventId) {
        EventInventory inventory = find(eventId);
        requireOwner(inventory, organizerId);
        return inventory;
    }

    /** Same as findOwned, but takes the event's row lock first. */
    public EventInventory lockOwned(UUID organizerId, UUID eventId) {
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Event inventory not found"));
        requireOwner(inventory, organizerId);
        return inventory;
    }

    private void requireOwner(EventInventory inventory, UUID organizerId) {
        if (inventory.getOrganizerId() == null || !inventory.getOrganizerId().equals(organizerId)) {
            throw new ResponseStatusException(FORBIDDEN, "Organizer does not own this event");
        }
    }
}
