package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationQuestionInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationQuestionInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutbox;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** An attendee registers, lists their registrations and cancels. */
@Service
public class RegistrationService {
    private final EventInventoryRepository inventoryRepository;
    private final RegistrationRepository registrationRepository;
    private final RegistrationAnswerRepository answerRepository;
    private final RegistrationTypeInventoryRepository typeInventoryRepository;
    private final RegistrationQuestionInventoryRepository questionInventoryRepository;
    private final TicketCodes ticketCodes;
    private final RegistrationOutbox outbox;
    private final RegistrationResponses responses;

    public RegistrationService(EventInventoryRepository inventoryRepository,
                               RegistrationRepository registrationRepository,
                               RegistrationAnswerRepository answerRepository,
                               RegistrationTypeInventoryRepository typeInventoryRepository,
                               RegistrationQuestionInventoryRepository questionInventoryRepository,
                               TicketCodes ticketCodes,
                               RegistrationOutbox outbox,
                               RegistrationResponses responses) {
        this.inventoryRepository = inventoryRepository;
        this.registrationRepository = registrationRepository;
        this.answerRepository = answerRepository;
        this.typeInventoryRepository = typeInventoryRepository;
        this.questionInventoryRepository = questionInventoryRepository;
        this.ticketCodes = ticketCodes;
        this.outbox = outbox;
        this.responses = responses;
    }

    @Transactional(readOnly = true)
    public List<RegistrationResponseDTO> listMyRegistrations(UUID attendeeId) {
        List<Registration> registrations = registrationRepository.findByAttendeeIdOrderByCreatedAtDesc(attendeeId);
        Map<UUID, EventInventory> inventories = inventoryRepository
                .findAllById(registrations.stream().map(Registration::getEventId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(EventInventory::getEventId, Function.identity()));
        return responses.toResponses(registrations, inventories::get);
    }

    @Transactional
    public RegistrationResponseDTO register(UUID eventId,
                                            UUID attendeeId,
                                            String attendeeEmail,
                                            String attendeeDisplayName,
                                            RegistrationRequestDTO request) {
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Event inventory not found"));
        var existing = registrationRepository.findByAttendeeIdAndIdempotencyKey(attendeeId, request.idempotencyKey());

        if (existing.isPresent()) {
            if (!existing.get().getEventId().equals(eventId)) {
                throw new ResponseStatusException(CONFLICT, "Idempotency key was already used for another event");
            }

            return responses.toResponse(existing.get(), inventory);
        }

        validateAnswers(eventId, request.answers());

        if (inventory.getEventStatus() != EventStatus.PUBLISHED) {
            throw new ResponseStatusException(CONFLICT, "Event is not available for registration");
        }

        if (!inventory.getStartsAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(CONFLICT, "Registration is closed");
        }

        if (inventory.getConfirmedCount() >= inventory.getCapacity()) {
            throw new ResponseStatusException(CONFLICT, "Event is sold out");
        }

        if (registrationRepository.existsByEventIdAndAttendeeIdAndStatus(eventId, attendeeId,
                RegistrationStatus.CONFIRMED)) {
            throw new ResponseStatusException(CONFLICT, "Attendee is already registered for this event");
        }

        RegistrationTypeInventory typeInventory = resolveRegistrationType(eventId, request.registrationTypeId());
        Instant now = Instant.now();
        Registration registration = new Registration();
        registration.setId(UUID.randomUUID());
        registration.setTicketCodeHash(ticketCodes.hash(ticketCodes.codeFor(registration.getId())));
        registration.setEventId(eventId);
        registration.setAttendeeId(attendeeId);
        registration.setAttendeeEmail(attendeeEmail);
        registration.setAttendeeDisplayNameSnapshot(attendeeDisplayName);
        registration.setRegistrationTypeId(typeInventory == null ? null : typeInventory.getRegistrationTypeId());
        registration.setRegistrationTypeNameSnapshot(typeInventory == null ? null : typeInventory.getName());
        registration.setStatus(RegistrationStatus.CONFIRMED);
        registration.setCheckInStatus(CheckInStatus.NOT_CHECKED_IN);
        registration.setIdempotencyKey(request.idempotencyKey());
        registration.setCreatedAt(now);

        inventory.setConfirmedCount(inventory.getConfirmedCount() + 1);

        if (typeInventory != null) {
            typeInventory.setConfirmedCount(typeInventory.getConfirmedCount() + 1);
        }

        Registration saved = registrationRepository.save(registration);
        saveRegistrationAnswers(saved.getId(), request.answers(), now);
        outbox.add(saved, inventory, "RegistrationConfirmed",
                RegistrationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, null);
        return responses.toResponse(saved, inventory);
    }

    @Transactional
    public RegistrationResponseDTO cancel(UUID registrationId, UUID attendeeId) {
        // Locks the event before loading the registration so its status is read under the lock
        UUID eventId = registrationRepository.findEventIdById(registrationId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found"));
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Event inventory not found"));
        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found"));

        if (!registration.getAttendeeId().equals(attendeeId)) {
            throw new ResponseStatusException(FORBIDDEN, "Cannot cancel another attendee's registration");
        }

        if (registration.getStatus() == RegistrationStatus.CANCELLED) {
            return responses.toResponse(registration, inventory);
        }

        registration.setStatus(RegistrationStatus.CANCELLED);
        registration.setCancelledAt(Instant.now());
        inventory.setConfirmedCount(Math.max(0, inventory.getConfirmedCount() - 1));

        if (registration.getRegistrationTypeId() != null) {
            typeInventoryRepository.findByRegistrationTypeIdForUpdate(registration.getRegistrationTypeId())
                    .ifPresent(type -> type.setConfirmedCount(Math.max(0, type.getConfirmedCount() - 1)));
        }

        outbox.add(registration, inventory, "RegistrationCancelled",
                RegistrationRabbitConfig.REGISTRATION_CANCELLED_ROUTING_KEY, "ATTENDEE");
        return responses.toResponse(registration, inventory);
    }

    @Transactional(readOnly = true)
    public CallerRegistrationDTO callerRegistration(UUID eventId, UUID attendeeId) {
        UUID registrationId = registrationRepository.findByEventIdAndAttendeeIdAndStatus(eventId, attendeeId,
                        RegistrationStatus.CONFIRMED)
                .map(Registration::getId)
                .orElse(null);
        return new CallerRegistrationDTO(registrationId);
    }

    private RegistrationTypeInventory resolveRegistrationType(UUID eventId, UUID registrationTypeId) {
        if (registrationTypeId == null) {
            if (typeInventoryRepository.existsByEventIdAndActiveTrue(eventId)) {
                throw new ResponseStatusException(BAD_REQUEST, "Registration type is required");
            }

            return null;
        }

        RegistrationTypeInventory typeInventory = typeInventoryRepository
                .findByRegistrationTypeIdForUpdate(registrationTypeId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration type inventory not found"));

        if (!typeInventory.getEventId().equals(eventId) || !typeInventory.isActive()) {
            throw new ResponseStatusException(CONFLICT, "Registration type is not available");
        }

        if (typeInventory.getConfirmedCount() >= typeInventory.getCapacity()) {
            throw new ResponseStatusException(CONFLICT, "Registration type is sold out");
        }

        return typeInventory;
    }

    /** Answers must match the event's active questions from EventPublished, and cover every required one. */
    private void validateAnswers(UUID eventId, List<RegistrationAnswerDTO> answers) {
        Map<UUID, Boolean> requiredById = questionInventoryRepository.findByEventId(eventId).stream()
                .collect(Collectors.toMap(RegistrationQuestionInventory::getQuestionId,
                        RegistrationQuestionInventory::isRequired));
        AnswerRules.requireAnswersMatchQuestions(answers, RegistrationAnswerDTO::questionId,
                answer -> answer.answerText() != null, requiredById, "this event");
    }

    private void saveRegistrationAnswers(UUID registrationId, List<RegistrationAnswerDTO> answers, Instant createdAt) {
        for (RegistrationAnswerDTO answer : answers) {
            RegistrationAnswer entity = new RegistrationAnswer();
            entity.setRegistrationId(registrationId);
            entity.setQuestionId(answer.questionId());
            entity.setAnswerText(answer.answerText());
            entity.setCreatedAt(createdAt);
            answerRepository.save(entity);
        }
    }
}
