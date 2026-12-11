package io.github.priyanarora.qeue.registrationservice.survey;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

record SurveyAnswerDTO(
        @NotNull(message = "Question id is required")
        UUID questionId,

        @Size(max = 4000, message = "Answer cannot exceed 4000 characters")
        String answerText,

        @Min(value = 1, message = "Rating must be between 1 and 5")
        @Max(value = 5, message = "Rating must be between 1 and 5")
        Integer ratingValue
) {
    // A missing, empty or whitespace-only text is stored and returned as null
    public SurveyAnswerDTO {
        answerText = answerText == null || answerText.isBlank() ? null : answerText;
    }
}
