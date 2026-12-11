package io.github.priyanarora.qeue.registrationservice.survey;

import java.util.List;

/** Maps survey submissions and their answers to their responses. */
final class SurveyMapper {
    private SurveyMapper() {
    }

    static SurveyAnswerResponseDTO toAnswer(SurveyAnswer answer) {
        return new SurveyAnswerResponseDTO(answer.getQuestionId(), answer.getAnswerText(), answer.getRatingValue());
    }

    static SurveySubmissionResponseDTO toResponse(SurveySubmission submission, List<SurveyAnswerResponseDTO> answers) {
        return new SurveySubmissionResponseDTO(
                submission.getId(),
                submission.getSurveyId(),
                submission.getEventId(),
                submission.getAttendeeId(),
                submission.getSubmittedAt(),
                answers
        );
    }
}
