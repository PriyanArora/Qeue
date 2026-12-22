package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.InventoryAccess;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationQuestionInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationQuestionInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.outbox.CancellationReason;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutbox;
import io.github.priyanarora.qeue.registrationservice.web.Paging;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** An attendee registers, lists their registrations and cancels. */
@Service
public class RegistrationService {
    private static final int DAILY_LIMIT = 20;
    private static final Duration DAILY_WINDOW = Duration.ofHours(24);

    private final EventInventoryRepository inventoryRepository;
    private final InventoryAccess inventoryAccess;
    private final RegistrationRepository registrationRepository;
    private final RegistrationAccess registrationAccess;
    private final RegistrationAnswerRepository answerRepository;
    private final RegistrationTypeInventoryRepository typeInventoryRepository;
    private final RegistrationQuestionInventoryRepository questionInventoryRepository;
    private final TicketCodes ticketCodes;
    private final RegistrationOutbox outbox;
    private final RegistrationResponses responses;

    public RegistrationService(EventInventoryRepository inventoryRepository,
                               InventoryAccess inventoryAccess,
                               RegistrationRepository registrationRepository,
                               RegistrationAccess registrationAccess,
                               RegistrationAnswerRepository answerRepository,
                               RegistrationTypeInventoryRepository typeInventoryRepository,
                               RegistrationQuestionInventoryRepository questionInventoryRepository,
                               TicketCodes ticketCodes,
                               RegistrationOutbox outbox,
                               RegistrationResponses responses) {
        this.inventoryRepository = inventoryRepository;
        this.inventoryAccess = inventoryAccess;
        this.registrationRepository = registrationRepository;
        this.registrationAccess = registrationAccess;
        this.answerRepository = answerRepository;
        this.typeInventoryRepository = typeInventoryRepository;
        this.questionInventoryRepository = questionInventoryRepository;
        this.ticketCodes = ticketCodes;
        this.outbox = outbox;
        this.responses = responses;
    }

    @Transactional(readOnly = true)
    public Page<RegistrationResponseDTO> listMyRegistrations(UUID attendeeId, Pageable page) {
        Pageable newestFirst = Paging.fixedOrder(page, RegistrationRepository.NEWEST_FIRST);
        Page<Registration> registrations = registrationRepository.findByAttendeeId(attendeeId, newestFirst);
        Map<UUID, EventInventory> inventories = inventoryRepository
                .findAllById(registrations.stream().map(Registration::getEventId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(EventInventory::getEventId, Function.identity()));
        return new PageImpl<>(responses.toResponses(registrations.getContent(), inventories::get),
                newestFirst, registrations.getTotalElements());
    }

    @Transactional
    public RegistrationResponseDTO register(UUID eventId, Attendee attendee, RegistrationRequestDTO request) {
        EventInventory inventory = inventoryAccess.lock(eventId);
        Optional<Registration> replay =
                registrationRepository.findByAttendeeIdAndIdempotencyKey(attendee.id(), request.idempotencyKey());

        if (replay.isPresent()) {
            return replayed(replay.get(), inventory);
        }

        validateAnswers(eventId, request.answers());
        Instant now = Instant.now();
        requireUnderDailyLimit(attendee.id(), now);
        inventory.requireOpen(now);
        inventory.takeSeat();

        if (registrationRepository.existsByEventIdAndAttendeeIdAndStatus(eventId, attendee.id(),
                RegistrationStatus.CONFIRMED)) {
            throw new ResponseStatusException(CONFLICT, "Attendee is already registered for this event");
        }

        Optional<RegistrationTypeInventory> type = resolveRegistrationType(eventId, request.registrationTypeId());
        type.ifPresent(RegistrationTypeInventory::takeSeat);
        Registration saved = registrationRepository.save(
                Registration.confirm(eventId, attendee, type, request.idempotencyKey(), ticketCodes, now));
        saveRegistrationAnswers(saved.getId(), request.answers(), now);
        outbox.confirmed(saved, inventory);
        return responses.toResponse(saved, inventory);
    }

    @Transactional
    public RegistrationResponseDTO cancel(UUID registrationId, UUID attendeeId) {
        // Locks the event before loading the registration so its status is read under the lock
        UUID eventId = registrationRepository.findEventIdById(registrationId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found"));
        EventInventory inventory = inventoryAccess.lock(eventId);
        Registration registration = registrationAccess.findOwned(registrationId, attendeeId);

        if (registration.cancel(inventory, Instant.now())) {
            releaseSeats(registration, inventory);
            outbox.cancelled(registration, inventory, CancellationReason.ATTENDEE);
        }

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

    private void releaseSeats(Registration registration, EventInventory inventory) {
        inventory.releaseSeat();

        if (registration.getRegistrationTypeId() != null) {
            typeInventoryRepository.findByRegistrationTypeIdForUpdate(registration.getRegistrationTypeId())
                    .orElseThrow()
                    .releaseSeat();
        }
    }

    // A replayed key returns its original registration, but only on the event it was first used for
    private RegistrationResponseDTO replayed(Registration registration, EventInventory inventory) {
        if (!registration.getEventId().equals(inventory.getEventId())) {
            throw new ResponseStatusException(CONFLICT, "Idempotency key was already used for another event");
        }

        return responses.toResponse(registration, inventory);
    }

    // Cancelled registrations count too, because each one sent emails
    // shortcut: parallel requests on different events can each pass the limit, lock per attendee if it must be exact
    private void requireUnderDailyLimit(UUID attendeeId, Instant now) {
        long registeredToday = registrationRepository.countByAttendeeIdAndCreatedAtAfter(attendeeId,
                now.minus(DAILY_WINDOW));

        if (registeredToday >= DAILY_LIMIT) {
            throw new ResponseStatusException(CONFLICT,
                    "At most " + DAILY_LIMIT + " registrations are allowed in 24 hours. Try again later.");
        }
    }

    private Optional<RegistrationTypeInventory> resolveRegistrationType(UUID eventId, UUID registrationTypeId) {
        if (registrationTypeId == null) {
            if (typeInventoryRepository.existsByEventIdAndActiveTrue(eventId)) {
                throw new ResponseStatusException(BAD_REQUEST, "Registration type is required");
            }

            return Optional.empty();
        }

        RegistrationTypeInventory typeInventory = typeInventoryRepository
                .findByRegistrationTypeIdForUpdate(registrationTypeId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration type not found"));

        if (!typeInventory.getEventId().equals(eventId) || !typeInventory.isActive()) {
            throw new ResponseStatusException(CONFLICT, "Registration type is not available");
        }

        return Optional.of(typeInventory);
    }

    /** Answers must match the event's active questions from EventPublished, and cover every required one. */
    private void validateAnswers(UUID eventId, List<RegistrationAnswerDTO> answers) {
        Map<UUID, RegistrationQuestionInventory> questions = questionInventoryRepository.findByEventId(eventId).stream()
                .collect(Collectors.toMap(RegistrationQuestionInventory::getQuestionId, Function.identity()));
        AnswerRules.requireAnswersMatchQuestions(answers, RegistrationAnswerDTO::questionId,
                RegistrationAnswerDTO::answerText, answer -> answer.answerText() != null, questions,
                RegistrationQuestionInventory::isRequired, "this event");
        boolean wrongType = answers.stream()
                .anyMatch(answer -> answer.answerText() != null
                        && !questions.get(answer.questionId()).getQuestionType().accepts(answer.answerText()));

        if (wrongType) {
            throw new ResponseStatusException(BAD_REQUEST, "Answer does not fit its question type");
        }
    }

    private void saveRegistrationAnswers(UUID registrationId, List<RegistrationAnswerDTO> answers, Instant createdAt) {
        List<RegistrationAnswer> entities = answers.stream()
                .map(answer -> {
                    RegistrationAnswer entity = new RegistrationAnswer();
                    entity.setRegistrationId(registrationId);
                    entity.setQuestionId(answer.questionId());
                    entity.setAnswerText(answer.answerText());
                    entity.setCreatedAt(createdAt);
                    return entity;
                })
                .toList();
        answerRepository.saveAll(entities);
    }
}
