package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.user.User;

import org.springframework.security.oauth2.jwt.Jwt;

/** Maps a user and their token to the auth responses. */
final class AuthMapper {
    private static final String BEARER = "Bearer";

    private AuthMapper() {
    }

    static UserResponseDTO toUser(User user) {
        return new UserResponseDTO(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole());
    }

    static AuthResponseDTO toAuth(User user, Jwt token) {
        return new AuthResponseDTO(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole(),
                BEARER,
                token.getTokenValue(),
                token.getExpiresAt()
        );
    }
}
