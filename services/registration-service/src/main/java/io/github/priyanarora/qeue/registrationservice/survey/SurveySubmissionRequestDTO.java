package io.github.priyanarora.qeue.registrationservice.survey;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SurveySubmissionRequestDTO(
        @NotNull(message = "Answers are required")
        @Size(max = 50, message = "At most 50 answers are allowed")
        List<@NotNull(message = "Answer cannot be null") @Valid SurveyAnswerDTO> answers
) {
}
