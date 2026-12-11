package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.springframework.http.HttpStatus.CONFLICT;

@Entity
@Table(name = "registrations")
public class Registration {
    // Postgres keeps microseconds, so a write returns the same time a later read does
    private static final ChronoUnit DATABASE_PRECISION = ChronoUnit.MICROS;

    // Assigned in code so the ticket hash can be written in the same insert
    @Id
    private UUID id;

    @Column(nullable = false)
    private UUID eventId;

    @Column(nullable = false)
    private UUID attendeeId;

    @Column(nullable = false, length = 320)
    private String attendeeEmail;

    @Column(nullable = false, length = 160)
    private String attendeeDisplayNameSnapshot;

    private UUID registrationTypeId;

    @Column(length = 120)
    private String registrationTypeNameSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RegistrationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CheckInStatus checkInStatus;

    private Instant checkedInAt;

    @Column(nullable = false, length = 128)
    private String ticketCodeHash;

    @Column(nullable = false, length = 120)
    private String idempotencyKey;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant cancelledAt;

    protected Registration() {
    }

    /** A new CONFIRMED registration, with its ticket hash written in the same insert. */
    public static Registration confirm(UUID eventId,
                                       Attendee attendee,
                                       Optional<RegistrationTypeInventory> type,
                                       String idempotencyKey,
                                       TicketCodes ticketCodes,
                                       Instant now) {
        Registration registration = new Registration();
        registration.id = UUID.randomUUID();
        registration.ticketCodeHash = ticketCodes.hash(ticketCodes.codeFor(registration.id));
        registration.eventId = eventId;
        registration.attendeeId = attendee.id();
        registration.attendeeEmail = attendee.email();
        registration.attendeeDisplayNameSnapshot = attendee.name();
        registration.registrationTypeId = type.map(RegistrationTypeInventory::getRegistrationTypeId).orElse(null);
        registration.registrationTypeNameSnapshot = type.map(RegistrationTypeInventory::getName).orElse(null);
        registration.status = RegistrationStatus.CONFIRMED;
        registration.checkInStatus = CheckInStatus.NOT_CHECKED_IN;
        registration.idempotencyKey = idempotencyKey;
        registration.createdAt = now.truncatedTo(DATABASE_PRECISION);
        return registration;
    }

    /** The attendee cancels a CONFIRMED registration and gets whether it changed, so its seat is released once. */
    public boolean cancel(EventInventory event, Instant now) {
        if (status == RegistrationStatus.CANCELLED) {
            return false;
        }

        event.requireNotEnded(now);

        if (checkInStatus == CheckInStatus.CHECKED_IN) {
            throw new ResponseStatusException(CONFLICT, "Checked-in registrations cannot be cancelled");
        }

        return cancelWithEvent(now);
    }

    /** The event's cancellation cancels a CONFIRMED registration, checked in or not. */
    public boolean cancelWithEvent(Instant now) {
        if (status == RegistrationStatus.CANCELLED) {
            return false;
        }

        status = RegistrationStatus.CANCELLED;
        cancelledAt = now.truncatedTo(DATABASE_PRECISION);
        return true;
    }

    /** Checks in a CONFIRMED registration and returns whether this was its first check-in. */
    public boolean checkIn(EventInventory event, Instant now) {
        if (status != RegistrationStatus.CONFIRMED) {
            throw new ResponseStatusException(CONFLICT, "Cancelled registrations cannot be checked in");
        }

        if (checkInStatus == CheckInStatus.CHECKED_IN) {
            return false;
        }

        event.requireNotEnded(now);

        checkInStatus = CheckInStatus.CHECKED_IN;
        checkedInAt = now.truncatedTo(DATABASE_PRECISION);
        return true;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public UUID getAttendeeId() {
        return attendeeId;
    }

    public String getAttendeeEmail() {
        return attendeeEmail;
    }

    public String getAttendeeDisplayNameSnapshot() {
        return attendeeDisplayNameSnapshot;
    }

    public UUID getRegistrationTypeId() {
        return registrationTypeId;
    }

    public String getRegistrationTypeNameSnapshot() {
        return registrationTypeNameSnapshot;
    }

    public RegistrationStatus getStatus() {
        return status;
    }

    public CheckInStatus getCheckInStatus() {
        return checkInStatus;
    }

    public Instant getCheckedInAt() {
        return checkedInAt;
    }

    public String getTicketCodeHash() {
        return ticketCodeHash;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }
}
