package io.github.priyanarora.qeue.registrationservice.web;

import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;

/** The caller, read from the gateway's X-User-* headers by {@link CurrentUserResolver} (AUTH-10). */
public record CurrentUser(UUID id, String email, String name, Role role) {

    /** The roles the gateway forwards in X-User-Role. */
    public enum Role {
        ORGANIZER,
        ATTENDEE
    }

    /** The caller's id, or 403 unless the caller is an attendee. */
    public UUID requireAttendeeId() {
        return requireRole(Role.ATTENDEE, "Attendee role is required");
    }

    /** The caller's id, or 403 unless the caller is an organizer. */
    public UUID requireOrganizerId() {
        return requireRole(Role.ORGANIZER, "Organizer role is required");
    }

    private UUID requireRole(Role expected, String message) {
        if (role != expected) {
            throw new ResponseStatusException(FORBIDDEN, message);
        }
        return id;
    }
}
