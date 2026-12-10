package io.github.priyanarora.qeue.eventservice.survey;

import java.util.List;

/** Maps surveys and their questions to their responses. */
final class SurveyMapper {
    private SurveyMapper() {
    }

    static SurveyQuestionResponseDTO toSurveyQuestion(SurveyQuestion question) {
        return new SurveyQuestionResponseDTO(
                question.getId(),
                question.getSurveyId(),
                question.getQuestionText(),
                question.getQuestionType(),
                question.isRequired(),
                question.getSortOrder()
        );
    }

    static SurveyResponseDTO toSurvey(Survey survey, List<SurveyQuestionResponseDTO> questions) {
        return new SurveyResponseDTO(
                survey.getId(),
                survey.getEventId(),
                survey.getTitle(),
                questions
        );
    }
}
