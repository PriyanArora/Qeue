package io.github.priyanarora.qeue.identityservice.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

record ResendVerificationRequestDTO(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 320, message = "Email must be 320 characters or fewer")
        @Pattern(regexp = "[\\x21-\\x7E]+", message = "Email must use printable ASCII characters only")
        String email
) {
    // Trims and lower-cases the email the same way sign-up and login do
    public ResendVerificationRequestDTO {
        email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
