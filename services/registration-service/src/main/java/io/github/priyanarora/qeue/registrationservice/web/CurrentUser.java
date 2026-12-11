package io.github.priyanarora.qeue.registrationservice.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;

/** The caller, read from the gateway's X-User-* headers by {@link CurrentUserResolver}. */
public record CurrentUser(UUID id, String email, String name, Role role) {
    private static final Logger log = LoggerFactory.getLogger(CurrentUser.class);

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
            log.warn("Wrong role action=forbidden userId={} role={} required={}", id, role, expected);
            throw new ResponseStatusException(FORBIDDEN, message);
        }

        return id;
    }
}
