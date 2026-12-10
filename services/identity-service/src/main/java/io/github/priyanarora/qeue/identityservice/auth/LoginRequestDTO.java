package io.github.priyanarora.qeue.identityservice.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record LoginRequestDTO(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 320, message = "Email must be 320 characters or fewer")
        @Pattern(regexp = "[\\x21-\\x7E]+", message = "Email must use printable ASCII characters only")
        String email,

        @NotBlank(message = "Password is required")
        @Size(max = 128, message = "Password must be 128 characters or fewer")
        String password
) {
    // Trims and lower-cases the email so checks, storage and login all see one form
    public LoginRequestDTO {
        email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
