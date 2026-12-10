package io.github.priyanarora.qeue.eventservice.agenda;

import java.util.UUID;

public record SpeakerResponseDTO(
        UUID id,
        UUID eventId,
        String name,
        String title,
        String organization,
        String bio,
        String photoUrl
) {
}
