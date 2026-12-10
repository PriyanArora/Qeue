package io.github.priyanarora.qeue.registrationservice.ticket;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record CheckInRequestDTO(
        @NotBlank(message = "Ticket code is required")
        @Size(max = 80, message = "Ticket code cannot exceed 80 characters")
        String ticketCode
) {
}
