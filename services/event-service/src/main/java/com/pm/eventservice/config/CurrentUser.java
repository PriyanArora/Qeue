package com.pm.eventservice.config;

import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;

/** The signed-in caller, read from the gateway's X-User-* headers by {@link CurrentUserResolver}. */
public record CurrentUser(UUID id, String email, String role) {

    // Second guard behind the gateway's route rule (AUTH-5).
    public UUID organizerId() {
        if (!"ORGANIZER".equals(role)) {
            throw new ResponseStatusException(FORBIDDEN, "Organizer role is required");
        }
        return id;
    }
}
