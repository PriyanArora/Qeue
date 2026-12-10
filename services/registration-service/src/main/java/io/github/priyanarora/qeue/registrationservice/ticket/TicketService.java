package io.github.priyanarora.qeue.registrationservice.ticket;

import io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.InventoryAccess;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutbox;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRepository;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus;
import io.github.priyanarora.qeue.registrationservice.registration.TicketCodes;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** An attendee reads their ticket; an organizer scans it at the door. */
@Service
public class TicketService {
    private final RegistrationRepository registrationRepository;
    private final InventoryAccess inventoryAccess;
    private final TicketCodes ticketCodes;
    private final RegistrationOutbox outbox;

    public TicketService(RegistrationRepository registrationRepository,
                         InventoryAccess inventoryAccess,
                         TicketCodes ticketCodes,
                         RegistrationOutbox outbox) {
        this.registrationRepository = registrationRepository;
        this.inventoryAccess = inventoryAccess;
        this.ticketCodes = ticketCodes;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public TicketResponseDTO getTicket(UUID registrationId, UUID attendeeId) {
        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found"));
        if (!registration.getAttendeeId().equals(attendeeId)) {
            throw new ResponseStatusException(FORBIDDEN, "Cannot view another attendee's ticket");
        }
        if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
            throw new ResponseStatusException(CONFLICT, "Only confirmed registrations have tickets");
        }
        return new TicketResponseDTO(
                registration.getId(),
                registration.getEventId(),
                ticketCodes.codeFor(registration.getId()),
                registration.getCreatedAt()
        );
    }

    @Transactional
    public CheckInResponseDTO checkIn(UUID organizerId, UUID eventId, CheckInRequestDTO request) {
        // Lock the event first, as cancel does, so the status check below cannot race a cancel (CAP-2).
        EventInventory inventory = inventoryAccess.lockOwned(organizerId, eventId);
        Registration registration = registrationRepository.findByEventIdAndTicketCodeHash(eventId, ticketCodes.hash(request.ticketCode()))
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found for ticket code"));
        if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
            throw new ResponseStatusException(CONFLICT, "Cancelled registrations cannot be checked in");
        }
        boolean firstCheckIn = registrationRepository.markCheckedIn(registration.getId(), organizerId, Instant.now()) == 1;
        registration = registrationRepository.findById(registration.getId())
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found for ticket code"));
        if (firstCheckIn) {
            outbox.add(registration, inventory, "CheckInCompleted", RegistrationRabbitConfig.CHECK_IN_COMPLETED_ROUTING_KEY, null);
        }
        return new CheckInResponseDTO(
                registration.getId(),
                registration.getAttendeeEmail(),
                registration.getCheckedInAt(),
                firstCheckIn
        );
    }
}
