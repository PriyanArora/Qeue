package io.github.priyanarora.qeue.eventservice.agenda;

import io.github.priyanarora.qeue.eventservice.event.Event;
import io.github.priyanarora.qeue.eventservice.web.EndsAfterStart;
import io.github.priyanarora.qeue.eventservice.web.SingleLine;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@EndsAfterStart
record SessionRequestDTO(
        @NotBlank(message = "Title is required")
        @Size(max = 160, message = "Title cannot exceed 160 characters")
        @SingleLine
        String title,

        @NotBlank(message = "Description is required")
        @Size(max = 4000, message = "Description cannot exceed 4000 characters")
        String description,

        @NotNull(message = "Start time is required")
        Instant startsAt,

        @NotNull(message = "End time is required")
        Instant endsAt,

        @NotBlank(message = "Room name is required")
        @Size(max = 120, message = "Room name cannot exceed 120 characters")
        @SingleLine
        String roomName,

        @NotNull(message = "Capacity is required")
        @Min(value = 1, message = "Capacity must be at least 1")
        @Max(value = Event.MAX_CAPACITY, message = "Capacity cannot exceed 100000")
        Integer capacity,

        @NotNull(message = "Status is required")
        SessionStatus status,

        @Size(max = 50, message = "A session cannot have more than 50 speakers")
        List<@NotNull(message = "Speaker id cannot be null") UUID> speakerIds
) implements EndsAfterStart.TimeRange {
}
