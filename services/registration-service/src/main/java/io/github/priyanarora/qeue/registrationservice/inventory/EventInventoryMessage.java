package io.github.priyanarora.qeue.registrationservice.inventory;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.group.GroupSequenceProvider;
import org.hibernate.validator.spi.group.DefaultGroupSequenceProvider;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** EventPublished, EventCancelled and SurveyPublished share this shape, and the type picks the required fields. */
@GroupSequenceProvider(EventInventoryMessage.TypeGroups.class)
record EventInventoryMessage(
        @NotNull Type eventType,
        @NotNull UUID eventId,
        @NotNull(groups = EventSnapshot.class) UUID organizerId,
        @NotBlank(groups = EventSnapshot.class) String title,
        @NotNull(groups = EventSnapshot.class) Instant startsAt,
        @NotNull(groups = EventSnapshot.class) Instant endsAt,
        @NotNull(groups = EventSnapshot.class) @Min(value = 1, groups = EventSnapshot.class) Integer capacity,
        @NotBlank(groups = EventSnapshot.class) String venueName,
        @NotBlank(groups = EventSnapshot.class) String timezone,
        @NotNull(groups = EventSnapshot.class)
        List<@NotNull(groups = EventSnapshot.class) @Valid RegistrationTypeProjection> registrationTypes,
        @NotNull(groups = EventSnapshot.class)
        List<@NotNull(groups = EventSnapshot.class) @Valid QuestionProjection> registrationQuestions,
        @NotNull(groups = SurveySnapshot.class) UUID surveyId,
        @NotNull(groups = SurveySnapshot.class)
        List<@NotNull(groups = SurveySnapshot.class) @Valid SurveyQuestionProjection> questions
) {
    public enum Type {
        @JsonProperty("EventPublished")
        EVENT_PUBLISHED,
        @JsonProperty("EventCancelled")
        EVENT_CANCELLED,
        @JsonProperty("SurveyPublished")
        SURVEY_PUBLISHED
    }

    /** Fields an EventPublished must carry. */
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
            @NotNull Boolean required,
            @NotNull QuestionType questionType
    ) {
    }

    public record SurveyQuestionProjection(
            @NotNull UUID questionId,
            @NotNull Boolean required,
            @NotNull QuestionType questionType
    ) {
    }

    /** Checks the shared fields first, then the group for the message's type, and EventCancelled has none. */
    public static class TypeGroups implements DefaultGroupSequenceProvider<EventInventoryMessage> {
        @Override
        public List<Class<?>> getValidationGroups(Class<?> klass, EventInventoryMessage message) {
            if (message == null || message.eventType() == null) {
                return List.of(EventInventoryMessage.class);
            }

            return switch (message.eventType()) {
                case EVENT_PUBLISHED -> List.of(EventInventoryMessage.class, EventSnapshot.class);
                case SURVEY_PUBLISHED -> List.of(EventInventoryMessage.class, SurveySnapshot.class);
                case EVENT_CANCELLED -> List.of(EventInventoryMessage.class);
            };
        }
    }
}
