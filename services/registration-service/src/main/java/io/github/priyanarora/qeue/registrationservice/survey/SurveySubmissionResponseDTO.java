package io.github.priyanarora.qeue.registrationservice.survey;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

record SurveySubmissionResponseDTO(
        UUID submissionId,
        UUID surveyId,
        UUID eventId,
        UUID attendeeId,
        Instant submittedAt,
        List<SurveyAnswerResponseDTO> answers
) {
}
