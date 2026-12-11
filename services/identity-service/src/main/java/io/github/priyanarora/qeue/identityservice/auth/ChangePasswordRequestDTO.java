package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.account.PasswordPolicy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.CodePointLength;

record ChangePasswordRequestDTO(
        @NotBlank(message = "Current password is required")
        @Size(max = 128, message = "Current password must be 128 characters or fewer")
        String currentPassword,

        @NotBlank(message = "New password is required")
        @CodePointLength(min = 15, max = 64, message = "Password must be between 15 and 64 characters")
        @PasswordPolicy
        String newPassword
) {
}
