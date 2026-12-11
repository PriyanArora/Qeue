package io.github.priyanarora.qeue.registrationservice.inventory;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
class InventoryController {
    private final AvailabilityService availabilityService;

    InventoryController(AvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    @GetMapping("/events/{eventId}/availability")
    public EventAvailabilityDTO availability(@PathVariable UUID eventId) {
        return availabilityService.availability(eventId);
    }
}
