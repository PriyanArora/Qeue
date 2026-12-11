package io.github.priyanarora.qeue.identityservice.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record VerifyRequestDTO(
        @NotBlank(message = "Token is required")
        @Size(max = 128, message = "Token must be 128 characters or fewer")
        String token,

        @NotBlank(message = "Password is required")
        @Size(max = 128, message = "Password must be 128 characters or fewer")
        String password
) {
}
