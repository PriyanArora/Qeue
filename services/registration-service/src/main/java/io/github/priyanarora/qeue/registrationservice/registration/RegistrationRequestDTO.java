package io.github.priyanarora.qeue.registrationservice.registration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record RegistrationRequestDTO(
        @NotBlank(message = "Idempotency key is required")
        @Size(max = 120, message = "Idempotency key must be 120 characters or fewer")
        String idempotencyKey,

        UUID registrationTypeId,

        @Size(max = 50, message = "At most 50 answers are allowed")
        List<@NotNull(message = "Answer cannot be null") @Valid RegistrationAnswerDTO> answers
) {
    // A missing answers list means no answers
    public RegistrationRequestDTO {
        answers = answers == null ? List.of() : answers;
    }
}
