package io.github.priyanarora.qeue.eventservice.event;

import io.github.priyanarora.qeue.eventservice.web.EndsAfterStart;
import io.github.priyanarora.qeue.eventservice.web.SingleLine;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

@EndsAfterStart
record EventRequestDTO(
        @NotBlank(message = "Title is required")
        @Size(max = 120, message = "Title cannot exceed 120 characters")
        @SingleLine
        String title,

        @NotBlank(message = "Description is required")
        @Size(max = 4000, message = "Description cannot exceed 4000 characters")
        String description,

        @NotNull(message = "Event format is required")
        EventFormat eventFormat,

        @NotBlank(message = "Category is required")
        @Size(max = 80, message = "Category cannot exceed 80 characters")
        @SingleLine
        String category,

        @Size(max = 500, message = "Banner image URL cannot exceed 500 characters")
        @Pattern(regexp = "(https://\\S+)?", message = "Banner image URL must start with https://")
        String bannerImageUrl,

        @NotBlank(message = "Venue name is required")
        @Size(max = 160, message = "Venue name cannot exceed 160 characters")
        @SingleLine
        String venueName,

        @NotBlank(message = "Venue city is required")
        @Size(max = 120, message = "Venue city cannot exceed 120 characters")
        @SingleLine
        String venueCity,

        @NotBlank(message = "Venue address is required")
        @Size(max = 240, message = "Venue address cannot exceed 240 characters")
        @SingleLine
        String venueAddress,

        @NotBlank(message = "Timezone is required")
        @Size(max = 80, message = "Timezone cannot exceed 80 characters")
        @IanaTimezone
        String timezone,

        @NotNull(message = "Start time is required")
        @Future(message = "Start time must be in the future")
        Instant startsAt,

        @NotNull(message = "End time is required")
        Instant endsAt,

        @NotNull(message = "Capacity is required")
        @Min(value = 1, message = "Capacity must be at least 1")
        @Max(value = Event.MAX_CAPACITY, message = "Capacity cannot exceed 100000")
        Integer capacity
) implements EndsAfterStart.TimeRange {
}
