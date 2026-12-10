package io.github.priyanarora.qeue.eventservice.setup;

import io.github.priyanarora.qeue.eventservice.event.QuestionType;

import java.util.UUID;

public record RegistrationQuestionResponseDTO(
        UUID id,
        UUID eventId,
        String questionText,
        QuestionType questionType,
        boolean required,
        Integer sortOrder,
        boolean active
) {
}
