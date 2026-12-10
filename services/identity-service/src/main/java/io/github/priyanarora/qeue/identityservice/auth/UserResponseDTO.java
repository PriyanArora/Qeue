package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.user.UserRole;

import java.util.UUID;

public record UserResponseDTO(
        UUID userId,
        String email,
        String displayName,
        UserRole role
) {
}
