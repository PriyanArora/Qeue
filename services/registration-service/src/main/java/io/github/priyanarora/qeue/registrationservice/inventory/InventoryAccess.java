package io.github.priyanarora.qeue.registrationservice.inventory;

import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Loads or locks an event's inventory and checks the organizer owns it, for every service that needs one. */
@Component
public class InventoryAccess {
    private final EventInventoryRepository inventoryRepository;

    InventoryAccess(EventInventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    public EventInventory find(UUID eventId) {
        return inventoryRepository.findById(eventId).orElseThrow(InventoryAccess::eventNotFound);
    }

    /** Takes the event's row lock, which every write holds first. */
    public EventInventory lock(UUID eventId) {
        return inventoryRepository.findByEventIdForUpdate(eventId).orElseThrow(InventoryAccess::eventNotFound);
    }

    public EventInventory findOwned(UUID organizerId, UUID eventId) {
        EventInventory inventory = find(eventId);
        requireOwner(inventory, organizerId);
        return inventory;
    }

    public EventInventory lockOwned(UUID organizerId, UUID eventId) {
        EventInventory inventory = lock(eventId);
        requireOwner(inventory, organizerId);
        return inventory;
    }

    private void requireOwner(EventInventory inventory, UUID organizerId) {
        if (!inventory.getOrganizerId().equals(organizerId)) {
            throw new ResponseStatusException(FORBIDDEN, "Organizer does not own this event");
        }
    }

    private static ResponseStatusException eventNotFound() {
        return new ResponseStatusException(NOT_FOUND, "Event not found");
    }
}
