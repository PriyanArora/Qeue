package com.pm.notificationworker.service;

import java.time.Instant;
import java.util.UUID;

public record RegistrationNotificationMessage(
        String eventType,
        UUID registrationId,
        UUID eventId,
        String eventTitle,
        String attendeeEmail,
        String startsAt,
        String venueName,
        String registrationTypeName,
        String reason,
        Instant cancelledAt
) {
}
