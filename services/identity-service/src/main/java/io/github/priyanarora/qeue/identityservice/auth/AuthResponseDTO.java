package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.user.UserRole;

import java.time.Instant;
import java.util.UUID;

public record AuthResponseDTO(
        UUID userId,
        String email,
        String displayName,
        UserRole role,
        String tokenType,
        String accessToken,
        Instant expiresAt
) {
}
