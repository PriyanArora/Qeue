package com.pm.registrationservice.dto;

import java.time.Instant;
import java.util.UUID;

public record CheckInResponseDTO(
        UUID registrationId,
        String attendeeEmail,
        Instant checkedInAt,
        boolean firstCheckIn
) {
}
