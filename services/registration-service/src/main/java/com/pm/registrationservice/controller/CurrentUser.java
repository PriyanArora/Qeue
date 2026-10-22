package com.pm.registrationservice.controller;

import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;

/** The caller, read from the gateway's X-User-* headers by {@link CurrentUserResolver} (AUTH-10). */
public record CurrentUser(UUID id, String email, String name, String role) {

    /** The caller's id, or 403 unless the caller is an attendee. */
    public UUID requireAttendeeId() {
        return requireRole("ATTENDEE", "Attendee role is required");
    }

    /** The caller's id, or 403 unless the caller is an organizer. */
    public UUID requireOrganizerId() {
        return requireRole("ORGANIZER", "Organizer role is required");
    }

    private UUID requireRole(String expected, String message) {
        if (!expected.equals(role)) {
            throw new ResponseStatusException(FORBIDDEN, message);
        }
        return id;
    }
}
