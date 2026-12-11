package io.github.priyanarora.qeue.registrationservice.inventory;

import java.util.List;

record EventAvailabilityDTO(
        int availableSeats,
        List<TypeAvailabilityDTO> registrationTypes
) {
}
