package com.pm.registrationservice.messaging;

import com.pm.registrationservice.model.QuestionType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** EventPublished, EventCancelled and SurveyPublished share this shape; SurveyPublished sets only eventId, surveyId and questions. */
public record EventInventoryMessage(
        String eventType,
        UUID eventId,
        UUID organizerId,
        String title,
        Instant startsAt,
        Integer capacity,
        String status,
        String venueName,
        String timezone,
        List<RegistrationTypeProjection> registrationTypes,
        List<QuestionProjection> registrationQuestions,
        UUID surveyId,
        List<SurveyQuestionProjection> questions
) {
    public record RegistrationTypeProjection(
            UUID registrationTypeId,
            String name,
            Integer capacity,
            Boolean active
    ) {
    }

    public record QuestionProjection(
            UUID questionId,
            Boolean required
    ) {
    }

    public record SurveyQuestionProjection(
            UUID questionId,
            Boolean required,
            QuestionType questionType
    ) {
    }
}
