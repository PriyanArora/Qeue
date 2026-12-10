package io.github.priyanarora.qeue.eventservice.survey;

import io.github.priyanarora.qeue.eventservice.event.QuestionType;

import java.util.UUID;

record SurveyQuestionResponseDTO(
        UUID id,
        UUID surveyId,
        String questionText,
        QuestionType questionType,
        boolean required,
        Integer sortOrder
) {
}
