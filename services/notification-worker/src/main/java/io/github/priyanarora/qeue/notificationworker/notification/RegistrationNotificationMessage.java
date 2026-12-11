package io.github.priyanarora.qeue.notificationworker.notification;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/** The payload of every registration-service message, checked once by notification-worker before it is used. */
public record RegistrationNotificationMessage(
        @NotNull RegistrationMessage eventType,
        @NotNull UUID registrationId,
        @NotNull UUID eventId,
        @NotBlank String eventTitle,
        @NotNull Instant startsAt,
        @NotBlank String timezone,
        String venueName,
        String registrationTypeName,
        @NotBlank String attendeeEmail,
        CancellationReason reason
) {
}
