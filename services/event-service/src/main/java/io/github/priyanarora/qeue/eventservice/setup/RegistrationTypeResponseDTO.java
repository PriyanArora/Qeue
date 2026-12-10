package io.github.priyanarora.qeue.eventservice.setup;

import java.util.UUID;

record RegistrationTypeResponseDTO(
        UUID id,
        UUID eventId,
        String name,
        String description,
        Integer capacity,
        boolean active,
        Integer sortOrder
) {
}
