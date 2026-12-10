package io.github.priyanarora.qeue.eventservice.agenda;

import io.github.priyanarora.qeue.eventservice.web.SingleLine;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SpeakerRequestDTO(
        @NotBlank(message = "Name is required")
        @Size(max = 160, message = "Name cannot exceed 160 characters")
        @SingleLine
        String name,

        @NotBlank(message = "Title is required")
        @Size(max = 160, message = "Title cannot exceed 160 characters")
        @SingleLine
        String title,

        @NotBlank(message = "Organization is required")
        @Size(max = 160, message = "Organization cannot exceed 160 characters")
        @SingleLine
        String organization,

        @NotBlank(message = "Bio is required")
        @Size(max = 4000, message = "Bio cannot exceed 4000 characters")
        String bio,

        @Size(max = 500, message = "Photo URL cannot exceed 500 characters")
        @Pattern(regexp = "(https://\\S+)?", message = "Photo URL must start with https://")
        String photoUrl
) {
}
