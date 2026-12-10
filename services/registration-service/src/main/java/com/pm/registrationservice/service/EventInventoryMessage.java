package com.pm.registrationservice.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.pm.registrationservice.model.QuestionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.group.GroupSequenceProvider;
import org.hibernate.validator.spi.group.DefaultGroupSequenceProvider;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** EventPublished, EventCancelled and SurveyPublished share this shape, and the type picks which fields are required (OUT-13). */
@GroupSequenceProvider(EventInventoryMessage.TypeGroups.class)
public record EventInventoryMessage(
        @NotNull Type eventType,
        @NotNull UUID eventId,
        @NotNull(groups = EventSnapshot.class) UUID organizerId,
        @NotBlank(groups = EventSnapshot.class) String title,
        @NotNull(groups = EventSnapshot.class) Instant startsAt,
        @NotNull(groups = EventSnapshot.class) @Min(value = 1, groups = EventSnapshot.class) Integer capacity,
        String venueName,
        String timezone,
        @NotNull(groups = EventSnapshot.class)
        List<@NotNull(groups = EventSnapshot.class) @Valid RegistrationTypeProjection> registrationTypes,
        @NotNull(groups = EventSnapshot.class)
        List<@NotNull(groups = EventSnapshot.class) @Valid QuestionProjection> registrationQuestions,
        @NotNull(groups = SurveySnapshot.class) UUID surveyId,
        @NotNull(groups = SurveySnapshot.class)
        List<@NotNull(groups = SurveySnapshot.class) @Valid SurveyQuestionProjection> questions
) {

    /** The message types on the wire. */
    public enum Type {
        @JsonProperty("EventPublished")
        EVENT_PUBLISHED,
        @JsonProperty("EventCancelled")
        EVENT_CANCELLED,
        @JsonProperty("SurveyPublished")
        SURVEY_PUBLISHED
    }

    /** Fields an EventPublished or EventCancelled must carry. */
    public interface EventSnapshot {
    }

    /** Fields a SurveyPublished must carry. */
    public interface SurveySnapshot {
    }

    public record RegistrationTypeProjection(
            @NotNull UUID registrationTypeId,
            @NotNull String name,
            @NotNull Integer capacity
    ) {
    }

    public record QuestionProjection(
            @NotNull UUID questionId,
            @NotNull Boolean required
    ) {
    }

    public record SurveyQuestionProjection(
            @NotNull UUID questionId,
            @NotNull Boolean required,
            @NotNull QuestionType questionType
    ) {
    }

    /** Checks the shared fields first, then the group for the message's type. */
    public static class TypeGroups implements DefaultGroupSequenceProvider<EventInventoryMessage> {

        @Override
        public List<Class<?>> getValidationGroups(Class<?> klass, EventInventoryMessage message) {
            if (message == null || message.eventType() == null) {
                return List.of(EventInventoryMessage.class);
            }

            Class<?> typeGroup = message.eventType() == Type.SURVEY_PUBLISHED ? SurveySnapshot.class : EventSnapshot.class;
            return List.of(EventInventoryMessage.class, typeGroup);
        }
    }
}
