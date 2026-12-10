package io.github.priyanarora.qeue.eventservice.agenda;

import java.util.UUID;

record SpeakerResponseDTO(
        UUID id,
        UUID eventId,
        String name,
        String title,
        String organization,
        String bio,
        String photoUrl
) {
}
