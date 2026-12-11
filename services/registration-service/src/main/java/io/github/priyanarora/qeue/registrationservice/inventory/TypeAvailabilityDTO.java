package io.github.priyanarora.qeue.registrationservice.inventory;

import java.util.UUID;

record TypeAvailabilityDTO(
        UUID registrationTypeId,
        int availableSeats
) {
}
