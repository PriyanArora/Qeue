package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.account.PasswordPolicy;
import io.github.priyanarora.qeue.identityservice.user.UserRole;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.CodePointLength;

import java.util.Locale;

record RegisterRequestDTO(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 320, message = "Email must be 320 characters or fewer")
        @Pattern(regexp = "[\\x21-\\x7E]+", message = "Email must use printable ASCII characters only")
        String email,

        @NotBlank(message = "Password is required")
        @CodePointLength(min = 15, max = 64, message = "Password must be between 15 and 64 characters")
        @PasswordPolicy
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
}
