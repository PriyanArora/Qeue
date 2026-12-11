package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;

import java.util.List;

/** Maps registrations and their answers to their responses. */
final class RegistrationMapper {
    private RegistrationMapper() {
    }

    static RegistrationAnswerDTO toAnswer(RegistrationAnswer answer) {
        return new RegistrationAnswerDTO(answer.getQuestionId(), answer.getAnswerText());
    }

    static RegistrationResponseDTO toResponse(Registration registration, EventInventory inventory,
            List<RegistrationAnswerDTO> answers) {
        return new RegistrationResponseDTO(
                registration.getId(),
                registration.getEventId(),
                inventory.getTitle(),
                inventory.getStartsAt(),
                registration.getAttendeeId(),
                registration.getAttendeeEmail(),
                registration.getAttendeeDisplayNameSnapshot(),
                registration.getRegistrationTypeId(),
                registration.getRegistrationTypeNameSnapshot(),
                registration.getStatus(),
                registration.getCheckInStatus(),
                registration.getCreatedAt(),
                registration.getCancelledAt(),
                registration.getCheckedInAt(),
                answers
        );
    }
}
