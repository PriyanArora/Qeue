package io.github.priyanarora.qeue.registrationservice.ticket;

import java.time.Instant;
import java.util.UUID;

public record CheckInResponseDTO(
        UUID registrationId,
        String attendeeEmail,
        Instant checkedInAt,
        boolean firstCheckIn
) {
}
