package io.github.priyanarora.qeue.registrationservice.ticket;

import io.github.priyanarora.qeue.registrationservice.registration.Registration;

/** Maps a registration to its ticket and check-in responses. */
final class TicketMapper {
    private TicketMapper() {
    }

    static TicketResponseDTO toTicket(Registration registration, String ticketCode) {
        return new TicketResponseDTO(
                registration.getId(),
                registration.getEventId(),
                ticketCode,
                registration.getCreatedAt()
        );
    }

    static CheckInResponseDTO toCheckIn(Registration registration, boolean firstCheckIn) {
        return new CheckInResponseDTO(
                registration.getId(),
                registration.getAttendeeEmail(),
                registration.getCheckedInAt(),
                firstCheckIn
        );
    }
}
