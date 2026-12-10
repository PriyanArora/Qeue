package io.github.priyanarora.qeue.eventservice.survey;

import io.github.priyanarora.qeue.eventservice.web.SingleLine;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SurveyRequestDTO(
        @NotBlank(message = "Title is required")
        @Size(max = 160, message = "Title cannot exceed 160 characters")
        @SingleLine
        String title,

        @NotEmpty(message = "A survey needs at least one question")
        @Size(max = 50, message = "A survey cannot have more than 50 questions")
        List<@NotNull(message = "Question cannot be null") @Valid SurveyQuestionRequestDTO> questions
) {
}
