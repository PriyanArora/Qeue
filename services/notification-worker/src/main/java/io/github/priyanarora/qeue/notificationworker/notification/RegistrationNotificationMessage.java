package io.github.priyanarora.qeue.notificationworker.notification;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/** A registration-service message, checked once by the consumer before the type lookup. */
public record RegistrationNotificationMessage(
        @NotNull String eventType,
        @NotNull UUID registrationId,
        @NotNull UUID eventId,
        @NotBlank String eventTitle,
        @NotBlank String attendeeEmail,
        String startsAt,
        String venueName,
        String registrationTypeName,
        String reason,
        Instant cancelledAt
) {
}
