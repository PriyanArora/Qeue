package io.github.priyanarora.qeue.registrationservice.analytics;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.InventoryAccess;
import io.github.priyanarora.qeue.registrationservice.registration.CheckInStatus;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** An organizer counts the registrations of their own event. */
@Service
class AnalyticsService {
    private final AnalyticsRepository analyticsRepository;
    private final InventoryAccess inventoryAccess;

    AnalyticsService(AnalyticsRepository analyticsRepository, InventoryAccess inventoryAccess) {
        this.analyticsRepository = analyticsRepository;
        this.inventoryAccess = inventoryAccess;
    }

    @Transactional(readOnly = true)
    EventAnalyticsResponseDTO analytics(UUID organizerId, UUID eventId) {
        EventInventory inventory = inventoryAccess.findOwned(organizerId, eventId);
        long confirmed = analyticsRepository.countByEventIdAndStatus(eventId, RegistrationStatus.CONFIRMED);
        long cancelled = analyticsRepository.countByEventIdAndStatus(eventId, RegistrationStatus.CANCELLED);
        long checkIns = analyticsRepository.countByEventIdAndStatusAndCheckInStatus(eventId,
                RegistrationStatus.CONFIRMED, CheckInStatus.CHECKED_IN);
        return AnalyticsMapper.toAnalytics(inventory, confirmed, cancelled, checkIns,
                analyticsRepository.countConfirmedByType(eventId));
    }
}
