package io.github.priyanarora.qeue.eventservice.event;

import java.time.Instant;
import java.util.UUID;

public record EventDetailResponseDTO(
        UUID id,
        String title,
        String description,
        EventFormat eventFormat,
        String category,
        String bannerImageUrl,
        String venueName,
        String venueCity,
        String venueAddress,
        String timezone,
        Instant startsAt,
        Instant endsAt,
        Integer capacity,
        EventStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
