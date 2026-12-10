package io.github.priyanarora.qeue.eventservice.survey;

import io.github.priyanarora.qeue.eventservice.event.QuestionType;
import io.github.priyanarora.qeue.eventservice.web.SingleLine;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SurveyQuestionRequestDTO(
        @NotBlank(message = "Question text is required")
        @Size(max = 500, message = "Question text cannot exceed 500 characters")
        @SingleLine
        String questionText,

        @NotNull(message = "Question type is required")
        QuestionType questionType,

        @NotNull(message = "Required flag is required")
        Boolean required,

        @NotNull(message = "Sort order is required")
        @Min(value = 0, message = "Sort order cannot be negative")
        Integer sortOrder
) {
}
