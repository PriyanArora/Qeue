package io.github.priyanarora.qeue.registrationservice.inventory;

import java.util.List;

/** Maps inventory rows to the public availability response. */
final class InventoryMapper {
    private InventoryMapper() {
    }

    static EventAvailabilityDTO toAvailability(EventInventory inventory, List<RegistrationTypeInventory> types) {
        int eventSeats = inventory.seatsLeft();
        List<TypeAvailabilityDTO> typeSeats = types.stream()
                .map(type -> new TypeAvailabilityDTO(type.getRegistrationTypeId(),
                        Math.min(type.seatsLeft(), eventSeats)))
                .toList();
        int typeSeatsSum = typeSeats.stream().mapToInt(TypeAvailabilityDTO::availableSeats).sum();
        // An event with types confirms only through a type with room
        int availableSeats = types.isEmpty() ? eventSeats : Math.min(eventSeats, typeSeatsSum);
        return new EventAvailabilityDTO(availableSeats, typeSeats);
    }
}
