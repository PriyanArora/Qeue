package com.pm.registrationservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SurveySubmissionRequestDTO(
        @NotNull(message = "Answers are required")
        @Valid
        List<SurveyAnswerDTO> answers
) {
}
