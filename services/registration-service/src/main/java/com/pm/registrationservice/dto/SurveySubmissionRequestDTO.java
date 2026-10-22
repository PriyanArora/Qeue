package com.pm.registrationservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SurveySubmissionRequestDTO(
        @NotNull(message = "Answers are required")
        @Valid
        @Size(max = 50, message = "At most 50 answers are allowed")
        List<SurveyAnswerDTO> answers
) {
}
