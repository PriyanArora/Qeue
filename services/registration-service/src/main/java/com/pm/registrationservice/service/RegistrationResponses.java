package com.pm.registrationservice.service;

import com.pm.registrationservice.dto.RegistrationAnswerDTO;
import com.pm.registrationservice.dto.RegistrationResponseDTO;
import com.pm.registrationservice.model.EventInventory;
import com.pm.registrationservice.model.Registration;
import com.pm.registrationservice.model.RegistrationAnswer;
import com.pm.registrationservice.repository.RegistrationAnswerRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds registration responses for the attendee and organizer services. */
@Component
class RegistrationResponses {
    private final RegistrationAnswerRepository answerRepository;

    RegistrationResponses(RegistrationAnswerRepository answerRepository) {
        this.answerRepository = answerRepository;
    }

    RegistrationResponseDTO toResponse(Registration registration, EventInventory inventory) {
        return toResponses(List.of(registration), eventId -> inventory).getFirst();
    }

    /** Loads every registration's answers in one query, not one per row. */
    List<RegistrationResponseDTO> toResponses(List<Registration> registrations, Function<UUID, EventInventory> inventoryByEventId) {
        Map<UUID, List<RegistrationAnswerDTO>> answers = answerRepository
                .findByRegistrationIdIn(registrations.stream().map(Registration::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(RegistrationAnswer::getRegistrationId,
                        Collectors.mapping(answer -> new RegistrationAnswerDTO(answer.getQuestionId(), answer.getAnswerText()),
                                Collectors.toList())));
        return registrations.stream()
                .map(registration -> toResponse(registration, inventoryByEventId.apply(registration.getEventId()),
                        answers.getOrDefault(registration.getId(), List.of())))
                .toList();
    }

    private RegistrationResponseDTO toResponse(Registration registration, EventInventory inventory, List<RegistrationAnswerDTO> answers) {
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
