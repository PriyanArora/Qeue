package io.github.priyanarora.qeue.eventservice.survey;

import java.util.List;
import java.util.UUID;

public record SurveyResponseDTO(
        UUID id,
        UUID eventId,
        String title,
        List<SurveyQuestionResponseDTO> questions
) {
}
