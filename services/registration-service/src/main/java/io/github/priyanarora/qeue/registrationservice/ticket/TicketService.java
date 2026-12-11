package io.github.priyanarora.qeue.registrationservice.ticket;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.InventoryAccess;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutbox;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationAccess;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRepository;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus;
import io.github.priyanarora.qeue.registrationservice.registration.TicketCodes;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** An attendee reads their ticket and an organizer scans it at the door. */
@Service
public class TicketService {
    private final RegistrationRepository registrationRepository;
    private final RegistrationAccess registrationAccess;
    private final InventoryAccess inventoryAccess;
    private final TicketCodes ticketCodes;
    private final RegistrationOutbox outbox;

    public TicketService(RegistrationRepository registrationRepository,
                         RegistrationAccess registrationAccess,
                         InventoryAccess inventoryAccess,
                         TicketCodes ticketCodes,
                         RegistrationOutbox outbox) {
        this.registrationRepository = registrationRepository;
        this.registrationAccess = registrationAccess;
        this.inventoryAccess = inventoryAccess;
        this.ticketCodes = ticketCodes;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public TicketResponseDTO getTicket(UUID registrationId, UUID attendeeId) {
        Registration registration = registrationAccess.findOwned(registrationId, attendeeId);

        if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
            throw new ResponseStatusException(CONFLICT, "Only confirmed registrations have tickets");
        }

        return TicketMapper.toTicket(registration, ticketCodes.codeFor(registration.getId()));
    }

    @Transactional
    public CheckInResponseDTO checkIn(UUID organizerId, UUID eventId, CheckInRequestDTO request) {
        // Locks the event first, as cancel does, so the check-in below cannot race a cancel
        EventInventory inventory = inventoryAccess.lockOwned(organizerId, eventId);
        Registration registration = registrationRepository.findByEventIdAndTicketCodeHash(eventId,
                ticketCodes.hash(request.ticketCode()))
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found for ticket code"));

        boolean firstCheckIn = registration.checkIn(inventory, Instant.now());

        if (firstCheckIn) {
            outbox.checkedIn(registration, inventory);
        }

        return TicketMapper.toCheckIn(registration, firstCheckIn);
    }
}
