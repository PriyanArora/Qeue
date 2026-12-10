package io.github.priyanarora.qeue.eventservice.setup;

/** Maps registration questions and types to their responses. */
final class SetupMapper {
    private SetupMapper() {
    }

    static RegistrationQuestionResponseDTO toQuestion(RegistrationQuestion question) {
        return new RegistrationQuestionResponseDTO(
                question.getId(),
                question.getEventId(),
                question.getQuestionText(),
                question.getQuestionType(),
                question.isRequired(),
                question.getSortOrder(),
                question.isActive()
        );
    }

    static RegistrationTypeResponseDTO toType(RegistrationType type) {
        return new RegistrationTypeResponseDTO(
                type.getId(),
                type.getEventId(),
                type.getName(),
                type.getDescription(),
                type.getCapacity(),
                type.isActive(),
                type.getSortOrder()
        );
    }
}
