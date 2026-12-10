package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.user.UserRole;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

import static java.nio.charset.StandardCharsets.UTF_8;

public record RegisterRequestDTO(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 320, message = "Email must be 320 characters or fewer")
        @Pattern(regexp = "[\\x21-\\x7E]+", message = "Email must use printable ASCII characters only")
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,

        @NotBlank(message = "Display name is required")
        @Size(max = 120, message = "Display name must be 120 characters or fewer")
        String displayName,

        @NotNull(message = "Role is required")
        UserRole role
) {
    // Trims and lower-cases the email so checks, storage and login all see one form
    public RegisterRequestDTO {
        email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    // BCrypt rejects more than 72 bytes, and @Size counts characters.
    @AssertTrue(message = "Password must be 72 bytes or fewer")
    public boolean isPasswordWithinBcryptLimit() {
        return password == null || password.getBytes(UTF_8).length <= 72;
    }
}
