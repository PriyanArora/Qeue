package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.account.PasswordPolicy;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.CodePointLength;

record ResetPasswordRequestDTO(
        @NotBlank(message = "Token is required")
        @Size(max = 128, message = "Token must be 128 characters or fewer")
        String token,

        @NotBlank(message = "Password is required")
        @CodePointLength(min = 15, max = 64, message = "Password must be between 15 and 64 characters")
        @PasswordPolicy
        String password
) {
}
