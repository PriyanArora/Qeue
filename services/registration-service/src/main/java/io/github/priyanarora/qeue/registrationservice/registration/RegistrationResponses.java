package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;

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
    List<RegistrationResponseDTO> toResponses(
            List<Registration> registrations,
            Function<UUID, EventInventory> inventoryByEventId) {
        Map<UUID, List<RegistrationAnswerResponseDTO>> answers = answerRepository
                .findByRegistrationIdIn(registrations.stream().map(Registration::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(RegistrationAnswer::getRegistrationId,
                        Collectors.mapping(RegistrationMapper::toAnswer, Collectors.toList())));
        return registrations.stream()
                .map(registration -> RegistrationMapper.toResponse(registration,
                        inventoryByEventId.apply(registration.getEventId()),
                        answers.getOrDefault(registration.getId(), List.of())))
                .toList();
    }
}
