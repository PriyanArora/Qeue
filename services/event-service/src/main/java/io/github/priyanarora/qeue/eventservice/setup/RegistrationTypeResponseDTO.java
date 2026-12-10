package io.github.priyanarora.qeue.eventservice.setup;

import java.util.UUID;

public record RegistrationTypeResponseDTO(
        UUID id,
        UUID eventId,
        String name,
        String description,
        Integer capacity,
        boolean active,
        Integer sortOrder
) {
}
