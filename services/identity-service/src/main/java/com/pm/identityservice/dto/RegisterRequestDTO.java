package com.pm.identityservice.dto;

import com.pm.identityservice.model.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterRequestDTO(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 320, message = "Email must be 320 characters or fewer")
        String email,

        @NotBlank(message = "Password is required")
        // BCrypt rejects more than 72 bytes. ponytail: counts chars, so a non-ASCII password over 72 bytes still 500s; add a byte-length check if that matters.
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,

        @NotBlank(message = "Display name is required")
        @Size(max = 120, message = "Display name must be 120 characters or fewer")
        String displayName,

        @NotNull(message = "Role is required")
        UserRole role
) {
}
