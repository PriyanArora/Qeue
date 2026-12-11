package io.github.priyanarora.qeue.eventservice.outbox;

import io.github.priyanarora.qeue.eventservice.event.QuestionType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The payload of each event-service message, one record per kind, built only by EventOutbox. */
sealed interface EventMessagePayload {
    EventMessage eventType();

    record EventPublishedMessage(
            EventMessage eventType,
            UUID eventId,
            UUID organizerId,
            String title,
            Instant startsAt,
            Instant endsAt,
            int capacity,
            String venueName,
            String timezone,
            List<RegistrationTypeProjection> registrationTypes,
            List<QuestionProjection> registrationQuestions
    ) implements EventMessagePayload {
    }

    record EventCancelledMessage(EventMessage eventType, UUID eventId) implements EventMessagePayload {
    }

    record SurveyPublishedMessage(
            EventMessage eventType,
            UUID eventId,
            UUID surveyId,
            List<QuestionProjection> questions
    ) implements EventMessagePayload {
    }

    record RegistrationTypeProjection(UUID registrationTypeId, String name, int capacity) {
    }

    record QuestionProjection(UUID questionId, boolean required, QuestionType questionType) {
    }
}
