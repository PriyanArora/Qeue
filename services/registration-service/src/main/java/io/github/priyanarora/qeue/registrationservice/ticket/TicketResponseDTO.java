package io.github.priyanarora.qeue.registrationservice.ticket;

import java.time.Instant;
import java.util.UUID;

public record TicketResponseDTO(
        UUID registrationId,
        UUID eventId,
        String ticketCode,
        Instant issuedAt
) {
}
