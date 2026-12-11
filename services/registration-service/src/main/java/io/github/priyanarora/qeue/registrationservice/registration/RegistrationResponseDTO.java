package io.github.priyanarora.qeue.registrationservice.registration;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RegistrationResponseDTO(
        UUID registrationId,
        UUID eventId,
        String eventTitle,
        Instant startsAt,
        String timezone,
        UUID attendeeId,
        String attendeeEmail,
        String attendeeDisplayNameSnapshot,
        UUID registrationTypeId,
        String registrationTypeNameSnapshot,
        RegistrationStatus status,
        CheckInStatus checkInStatus,
        Instant createdAt,
        Instant cancelledAt,
        Instant checkedInAt,
        List<RegistrationAnswerResponseDTO> answers
) {
}
