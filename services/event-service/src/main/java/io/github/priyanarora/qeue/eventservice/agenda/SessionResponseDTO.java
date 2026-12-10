package io.github.priyanarora.qeue.eventservice.agenda;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SessionResponseDTO(
        UUID id,
        UUID eventId,
        String title,
        String description,
        Instant startsAt,
        Instant endsAt,
        String roomName,
        Integer capacity,
        SessionStatus status,
        List<SpeakerResponseDTO> speakers
) {
}
