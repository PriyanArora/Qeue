package io.github.priyanarora.qeue.registrationservice.inventory;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** Anyone reads how many seats a published event and its types still have. */
@Service
class AvailabilityService {
    private final EventInventoryRepository eventInventoryRepository;
    private final RegistrationTypeInventoryRepository typeInventoryRepository;

    AvailabilityService(EventInventoryRepository eventInventoryRepository,
            RegistrationTypeInventoryRepository typeInventoryRepository) {
        this.eventInventoryRepository = eventInventoryRepository;
        this.typeInventoryRepository = typeInventoryRepository;
    }

    @Transactional(readOnly = true)
    EventAvailabilityDTO availability(UUID eventId) {
        EventInventory inventory = eventInventoryRepository.findById(eventId)
                .filter(event -> event.getEventStatus() == EventStatus.PUBLISHED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event not found"));
        return InventoryMapper.toAvailability(inventory, typeInventoryRepository.findByEventIdAndActiveTrue(eventId));
    }
}
