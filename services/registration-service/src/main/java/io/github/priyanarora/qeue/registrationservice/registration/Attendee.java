package io.github.priyanarora.qeue.registrationservice.registration;

import java.util.UUID;

/** The signed-in attendee a new registration is for. */
public record Attendee(UUID id, String email, String name) {
}
