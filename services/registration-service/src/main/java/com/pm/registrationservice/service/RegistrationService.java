package com.pm.registrationservice.service;

import com.pm.registrationservice.config.RegistrationRabbitConfig;
import com.pm.registrationservice.dto.*;
import com.pm.registrationservice.model.*;
import com.pm.registrationservice.repository.*;
import com.pm.registrationservice.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class RegistrationService {
    private final EventInventoryRepository inventoryRepository;
    private final RegistrationRepository registrationRepository;
    private final RegistrationAnswerRepository answerRepository;
    private final RegistrationTypeInventoryRepository typeInventoryRepository;
    private final RegistrationQuestionInventoryRepository questionInventoryRepository;
    private final SurveyQuestionInventoryRepository surveyQuestionInventoryRepository;
    private final SurveySubmissionRepository surveySubmissionRepository;
    private final SurveyAnswerRepository surveyAnswerRepository;
    private final RegistrationOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final TicketCodes ticketCodes;

    public RegistrationService(EventInventoryRepository inventoryRepository,
                               RegistrationRepository registrationRepository,
                               RegistrationAnswerRepository answerRepository,
                               RegistrationTypeInventoryRepository typeInventoryRepository,
                               RegistrationQuestionInventoryRepository questionInventoryRepository,
                               SurveyQuestionInventoryRepository surveyQuestionInventoryRepository,
                               SurveySubmissionRepository surveySubmissionRepository,
                               SurveyAnswerRepository surveyAnswerRepository,
                               RegistrationOutboxRepository outboxRepository,
                               ObjectMapper objectMapper,
                               TicketCodes ticketCodes) {
        this.inventoryRepository = inventoryRepository;
        this.registrationRepository = registrationRepository;
        this.answerRepository = answerRepository;
        this.typeInventoryRepository = typeInventoryRepository;
        this.questionInventoryRepository = questionInventoryRepository;
        this.surveyQuestionInventoryRepository = surveyQuestionInventoryRepository;
        this.surveySubmissionRepository = surveySubmissionRepository;
        this.surveyAnswerRepository = surveyAnswerRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.ticketCodes = ticketCodes;
    }

    @Transactional(readOnly = true)
    public List<RegistrationResponseDTO> listMyRegistrations(UUID attendeeId) {
        List<Registration> registrations = registrationRepository.findByAttendeeIdOrderByCreatedAtDesc(attendeeId);
        Map<UUID, EventInventory> inventories = inventoryRepository
                .findAllById(registrations.stream().map(Registration::getEventId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(EventInventory::getEventId, Function.identity()));
        return toResponses(registrations, inventories::get);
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
            return toResponse(existing.get(), inventory);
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
        if (registrationRepository.existsByEventIdAndAttendeeIdAndStatus(eventId, attendeeId, RegistrationStatus.CONFIRMED)) {
            throw new ResponseStatusException(CONFLICT, "Attendee is already registered for this event");
        }

        RegistrationTypeInventory typeInventory = resolveRegistrationType(eventId, request.registrationTypeId());
        Instant now = Instant.now();
        Registration registration = new Registration();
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
        saved.setTicketCodeHash(ticketCodes.hash(ticketCodes.codeFor(saved.getId())));
        saved.setTicketCodeIssuedAt(now);
        saveRegistrationAnswers(saved.getId(), request.answers(), now);
        createOutboxMessage(saved, inventory, "RegistrationConfirmed", RegistrationRabbitConfig.REGISTRATION_CONFIRMED_ROUTING_KEY, null);
        return toResponse(saved, inventory);
    }

    @Transactional
    public RegistrationResponseDTO cancel(UUID registrationId, UUID attendeeId) {
        // Lock the event before loading the registration so its status is read under the lock (CAP-13).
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
            return toResponse(registration, inventory);
        }
        registration.setStatus(RegistrationStatus.CANCELLED);
        registration.setCancelledAt(Instant.now());
        inventory.setConfirmedCount(Math.max(0, inventory.getConfirmedCount() - 1));
        if (registration.getRegistrationTypeId() != null) {
            typeInventoryRepository.findByRegistrationTypeIdForUpdate(registration.getRegistrationTypeId())
                    .ifPresent(type -> type.setConfirmedCount(Math.max(0, type.getConfirmedCount() - 1)));
        }
        createOutboxMessage(registration, inventory, "RegistrationCancelled", RegistrationRabbitConfig.REGISTRATION_CANCELLED_ROUTING_KEY, "ATTENDEE");
        return toResponse(registration, inventory);
    }

    /**
     * EventCancelled cascade (CXL-7, CXL-8). The caller already holds the event and type locks (CAP-2)
     * and zeroes their counts. A replay finds nothing CONFIRMED, so it writes nothing (CXL-9).
     */
    @Transactional
    public int cancelConfirmedRegistrations(EventInventory inventory) {
        List<Registration> confirmed = registrationRepository.findByEventIdAndStatus(inventory.getEventId(), RegistrationStatus.CONFIRMED);
        Instant now = Instant.now();
        for (Registration registration : confirmed) {
            registration.setStatus(RegistrationStatus.CANCELLED);
            registration.setCancelledAt(now);
            createOutboxMessage(registration, inventory, "RegistrationCancelled", RegistrationRabbitConfig.REGISTRATION_CANCELLED_ROUTING_KEY, "EVENT_CANCELLED");
        }
        return confirmed.size();
    }

    @Transactional(readOnly = true)
    public List<RegistrationResponseDTO> listOrganizerRegistrations(UUID organizerId,
                                                                    UUID eventId,
                                                                    RegistrationStatus status,
                                                                    UUID registrationTypeId,
                                                                    String query,
                                                                    RegistrationSort sort) {
        EventInventory inventory = findOrganizerInventory(organizerId, eventId);
        String normalizedQuery = query == null ? "" : query.toLowerCase(Locale.ROOT);
        // ponytail: text match stays in memory to avoid LIKE escaping; move it into the query if events grow past a few thousand rows.
        List<Registration> registrations = registrationRepository.findForOrganizer(eventId, status, registrationTypeId, sort.sort())
                .stream()
                .filter(registration -> normalizedQuery.isBlank()
                        || registration.getAttendeeEmail().toLowerCase(Locale.ROOT).contains(normalizedQuery)
                        || registration.getAttendeeDisplayNameSnapshot().toLowerCase(Locale.ROOT).contains(normalizedQuery))
                .toList();
        return toResponses(registrations, id -> inventory);
    }

    @Transactional(readOnly = true)
    public RegistrationResponseDTO getOrganizerRegistration(UUID organizerId, UUID eventId, UUID registrationId) {
        EventInventory inventory = findOrganizerInventory(organizerId, eventId);
        Registration registration = registrationRepository.findByIdAndEventId(registrationId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found"));
        return toResponse(registration, inventory);
    }

    @Transactional(readOnly = true)
    public String exportOrganizerRegistrations(UUID organizerId, UUID eventId) {
        EventInventory inventory = findOrganizerInventory(organizerId, eventId);
        List<RegistrationResponseDTO> registrations = toResponses(registrationRepository.findByEventIdOrderByCreatedAtDesc(eventId), id -> inventory);
        StringBuilder csv = new StringBuilder();
        csv.append("registrationId,eventId,attendeeEmail,attendeeDisplayName,registrationType,status,checkInStatus,registeredAt,cancelledAt,checkedInAt,answers\n");
        for (RegistrationResponseDTO registration : registrations) {
            csv.append(csv(registration.registrationId()));
            csv.append(',').append(csv(registration.eventId()));
            csv.append(',').append(csv(registration.attendeeEmail()));
            csv.append(',').append(csv(registration.attendeeDisplayNameSnapshot()));
            csv.append(',').append(csv(registration.registrationTypeNameSnapshot()));
            csv.append(',').append(csv(registration.status()));
            csv.append(',').append(csv(registration.checkInStatus()));
            csv.append(',').append(csv(registration.createdAt()));
            csv.append(',').append(csv(registration.cancelledAt()));
            csv.append(',').append(csv(registration.checkedInAt()));
            csv.append(',').append(csv(registration.answers().stream()
                    .map(answer -> answer.questionId() + "=" + answer.answerText())
                    .collect(Collectors.joining("; "))));
            csv.append('\n');
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public TicketResponseDTO getTicket(UUID registrationId, UUID attendeeId) {
        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found"));
        if (!registration.getAttendeeId().equals(attendeeId)) {
            throw new ResponseStatusException(FORBIDDEN, "Cannot view another attendee's ticket");
        }
        if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
            throw new ResponseStatusException(CONFLICT, "Only confirmed registrations have tickets");
        }
        return new TicketResponseDTO(
                registration.getId(),
                registration.getEventId(),
                ticketCodes.codeFor(registration.getId()),
                registration.getTicketCodeIssuedAt()
        );
    }

    /** Recomputes every confirmed ticket hash, covering rows from before derived codes and a changed secret. */
    // ponytail: reads all CONFIRMED rows at each boot; move to a one-off job once that gets slow.
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recomputeTicketHashes() {
        for (Registration registration : registrationRepository.findByStatus(RegistrationStatus.CONFIRMED)) {
            String hash = ticketCodes.hash(ticketCodes.codeFor(registration.getId()));
            if (!hash.equals(registration.getTicketCodeHash())) {
                registrationRepository.updateTicketCodeHash(registration.getId(), hash);
            }
        }
    }

    @Transactional
    public CheckInResponseDTO checkIn(UUID organizerId, UUID eventId, CheckInRequestDTO request) {
        // Lock the event first, as cancel does, so the status check below cannot race a cancel (CAP-2).
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Event inventory not found"));
        requireOwner(inventory, organizerId);
        Registration registration = registrationRepository.findByEventIdAndTicketCodeHash(eventId, ticketCodes.hash(request.ticketCode()))
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found for ticket code"));
        if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
            throw new ResponseStatusException(CONFLICT, "Cancelled registrations cannot be checked in");
        }
        boolean firstCheckIn = registrationRepository.markCheckedIn(registration.getId(), organizerId, Instant.now()) == 1;
        registration = registrationRepository.findById(registration.getId())
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found for ticket code"));
        if (firstCheckIn) {
            createOutboxMessage(registration, inventory, "CheckInCompleted", RegistrationRabbitConfig.CHECK_IN_COMPLETED_ROUTING_KEY, null);
        }
        return new CheckInResponseDTO(
                registration.getCheckInStatus(),
                registration.getId(),
                registration.getAttendeeEmail(),
                registration.getCheckedInAt(),
                firstCheckIn
        );
    }

    @Transactional(readOnly = true)
    public EventAnalyticsResponseDTO analytics(UUID organizerId, UUID eventId) {
        EventInventory inventory = findOrganizerInventory(organizerId, eventId);
        long confirmed = registrationRepository.countByEventIdAndStatus(eventId, RegistrationStatus.CONFIRMED);
        long cancelled = registrationRepository.countByEventIdAndStatus(eventId, RegistrationStatus.CANCELLED);
        long checkIns = registrationRepository.countByEventIdAndCheckInStatus(eventId, CheckInStatus.CHECKED_IN);
        return new EventAnalyticsResponseDTO(
                inventory.getCapacity(),
                confirmed,
                cancelled,
                Math.max(0, inventory.getCapacity() - confirmed),
                checkIns,
                Math.max(0, confirmed - checkIns),
                registrationRepository.countConfirmedByType(eventId)
        );
    }

    @Transactional
    public SurveySubmissionResponseDTO submitSurvey(UUID eventId,
                                                    UUID surveyId,
                                                    UUID attendeeId,
                                                    SurveySubmissionRequestDTO request) {
        registrationRepository.findFirstByEventIdAndAttendeeIdAndStatus(eventId, attendeeId, RegistrationStatus.CONFIRMED)
                .orElseThrow(() -> new ResponseStatusException(FORBIDDEN, "Only confirmed attendees can submit this survey"));
        if (!surveyId.equals(findInventory(eventId).getActiveSurveyId())) {
            throw new ResponseStatusException(NOT_FOUND, "Survey not found");
        }
        if (surveySubmissionRepository.existsBySurveyIdAndAttendeeId(surveyId, attendeeId)) {
            throw new ResponseStatusException(CONFLICT, "Survey already submitted");
        }
        validateSurveyAnswers(surveyId, request.answers());
        SurveySubmission submission = new SurveySubmission();
        submission.setSurveyId(surveyId);
        submission.setEventId(eventId);
        submission.setAttendeeId(attendeeId);
        submission.setSubmittedAt(Instant.now());
        SurveySubmission saved = surveySubmissionRepository.save(submission);
        saveSurveyAnswers(saved.getId(), request.answers());
        return toSurveySubmissionResponses(List.of(saved)).getFirst();
    }

    @Transactional(readOnly = true)
    public List<SurveySubmissionResponseDTO> listSurveyResponses(UUID organizerId, UUID eventId, UUID surveyId) {
        findOrganizerInventory(organizerId, eventId);
        return toSurveySubmissionResponses(surveySubmissionRepository.findByEventIdAndSurveyIdOrderBySubmittedAtDesc(eventId, surveyId));
    }

    private RegistrationTypeInventory resolveRegistrationType(UUID eventId, UUID registrationTypeId) {
        if (registrationTypeId == null) {
            if (typeInventoryRepository.existsByEventIdAndActiveTrue(eventId)) {
                throw new ResponseStatusException(BAD_REQUEST, "Registration type is required");
            }
            return null;
        }
        RegistrationTypeInventory typeInventory = typeInventoryRepository.findByRegistrationTypeIdForUpdate(registrationTypeId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration type inventory not found"));
        if (!typeInventory.getEventId().equals(eventId) || !typeInventory.isActive()) {
            throw new ResponseStatusException(CONFLICT, "Registration type is not available");
        }
        if (typeInventory.getConfirmedCount() >= typeInventory.getCapacity()) {
            throw new ResponseStatusException(CONFLICT, "Registration type is sold out");
        }
        return typeInventory;
    }

    private EventInventory findInventory(UUID eventId) {
        return inventoryRepository.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Event inventory not found"));
    }

    private EventInventory findOrganizerInventory(UUID organizerId, UUID eventId) {
        EventInventory inventory = findInventory(eventId);
        requireOwner(inventory, organizerId);
        return inventory;
    }

    private void requireOwner(EventInventory inventory, UUID organizerId) {
        if (inventory.getOrganizerId() == null || !inventory.getOrganizerId().equals(organizerId)) {
            throw new ResponseStatusException(FORBIDDEN, "Organizer does not own this event");
        }
    }

    /** Answers must match the event's active questions from EventPublished, and cover every required one (CAP-11). */
    private void validateAnswers(UUID eventId, List<RegistrationAnswerDTO> answers) {
        Map<UUID, Boolean> requiredById = questionInventoryRepository.findByEventId(eventId).stream()
                .collect(Collectors.toMap(RegistrationQuestionInventory::getQuestionId, RegistrationQuestionInventory::isRequired));
        requireAnswersMatchQuestions(answers == null ? List.of() : answers, RegistrationAnswerDTO::questionId,
                answer -> StringUtils.hasText(answer.answerText()), requiredById, "this event");
    }

    /** Same rules for the survey's questions from SurveyPublished, plus a rating goes only to a rating question (CAP-12). */
    private void validateSurveyAnswers(UUID surveyId, List<SurveyAnswerDTO> answers) {
        Map<UUID, SurveyQuestionInventory> questions = surveyQuestionInventoryRepository.findBySurveyId(surveyId).stream()
                .collect(Collectors.toMap(SurveyQuestionInventory::getQuestionId, Function.identity()));
        Map<UUID, Boolean> requiredById = questions.values().stream()
                .collect(Collectors.toMap(SurveyQuestionInventory::getQuestionId, SurveyQuestionInventory::isRequired));
        requireAnswersMatchQuestions(answers, SurveyAnswerDTO::questionId,
                answer -> answer.ratingValue() != null || StringUtils.hasText(answer.answerText()), requiredById, "this survey");
        for (SurveyAnswerDTO answer : answers) {
            boolean rating = questions.get(answer.questionId()).getQuestionType() == QuestionType.RATING_1_TO_5;
            if (rating ? StringUtils.hasText(answer.answerText()) : answer.ratingValue() != null) {
                throw new ResponseStatusException(BAD_REQUEST, "Answer does not match the question type");
            }
        }
    }

    private <T> void requireAnswersMatchQuestions(List<T> answers, Function<T, UUID> questionId, Predicate<T> isAnswered,
                                                  Map<UUID, Boolean> requiredById, String owner) {
        Set<UUID> seen = new HashSet<>();
        Set<UUID> answered = new HashSet<>();
        for (T answer : answers) {
            UUID id = questionId.apply(answer);
            if (!seen.add(id)) {
                throw new ResponseStatusException(BAD_REQUEST, "Each question can be answered only once");
            }
            if (!requiredById.containsKey(id)) {
                throw new ResponseStatusException(BAD_REQUEST, "Question does not belong to " + owner);
            }
            if (isAnswered.test(answer)) {
                answered.add(id);
            }
        }
        boolean missingRequired = requiredById.entrySet().stream()
                .anyMatch(question -> question.getValue() && !answered.contains(question.getKey()));
        if (missingRequired) {
            throw new ResponseStatusException(BAD_REQUEST, "Every required question needs an answer");
        }
    }

    private void saveRegistrationAnswers(UUID registrationId, List<RegistrationAnswerDTO> answers, Instant createdAt) {
        if (answers == null) {
            return;
        }
        for (RegistrationAnswerDTO answer : answers) {
            RegistrationAnswer entity = new RegistrationAnswer();
            entity.setRegistrationId(registrationId);
            entity.setQuestionId(answer.questionId());
            entity.setAnswerText(answer.answerText() == null ? "" : answer.answerText());
            entity.setCreatedAt(createdAt);
            answerRepository.save(entity);
        }
    }

    private void saveSurveyAnswers(UUID submissionId, List<SurveyAnswerDTO> answers) {
        if (answers == null) {
            return;
        }
        for (SurveyAnswerDTO answer : answers) {
            SurveyAnswer entity = new SurveyAnswer();
            entity.setSubmissionId(submissionId);
            entity.setQuestionId(answer.questionId());
            entity.setAnswerText(answer.answerText());
            entity.setRatingValue(answer.ratingValue());
            surveyAnswerRepository.save(entity);
        }
    }

    private RegistrationResponseDTO toResponse(Registration registration, EventInventory inventory) {
        return toResponses(List.of(registration), eventId -> inventory).getFirst();
    }

    /** Loads every registration's answers in one query, not one per row. */
    private List<RegistrationResponseDTO> toResponses(List<Registration> registrations, Function<UUID, EventInventory> inventoryByEventId) {
        Map<UUID, List<RegistrationAnswerDTO>> answers = answerRepository
                .findByRegistrationIdIn(registrations.stream().map(Registration::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(RegistrationAnswer::getRegistrationId,
                        Collectors.mapping(this::toAnswerDTO, Collectors.toList())));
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

    private RegistrationAnswerDTO toAnswerDTO(RegistrationAnswer answer) {
        return new RegistrationAnswerDTO(answer.getQuestionId(), answer.getAnswerText());
    }

    /** Loads every submission's answers in one query, not one per row. */
    private List<SurveySubmissionResponseDTO> toSurveySubmissionResponses(List<SurveySubmission> submissions) {
        Map<UUID, List<SurveyAnswerDTO>> answers = surveyAnswerRepository
                .findBySubmissionIdIn(submissions.stream().map(SurveySubmission::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(SurveyAnswer::getSubmissionId,
                        Collectors.mapping(this::toSurveyAnswerDTO, Collectors.toList())));
        return submissions.stream()
                .map(submission -> new SurveySubmissionResponseDTO(
                        submission.getId(),
                        submission.getSurveyId(),
                        submission.getEventId(),
                        submission.getAttendeeId(),
                        submission.getSubmittedAt(),
                        answers.getOrDefault(submission.getId(), List.of())
                ))
                .toList();
    }

    private SurveyAnswerDTO toSurveyAnswerDTO(SurveyAnswer answer) {
        return new SurveyAnswerDTO(answer.getQuestionId(), answer.getAnswerText(), answer.getRatingValue());
    }

    /** {@code reason} is ATTENDEE or EVENT_CANCELLED on RegistrationCancelled, null otherwise (CAP-14, CXL-8). */
    private void createOutboxMessage(Registration registration, EventInventory inventory, String eventType, String routingKey, String reason) {
        RegistrationOutboxMessage message = new RegistrationOutboxMessage();
        message.setAggregateId(registration.getId());
        message.setEventType(eventType);
        message.setRoutingKey(routingKey);
        message.setPayloadJson(toPayloadJson(registration, inventory, eventType, reason));
        message.setStatus(OutboxStatus.PENDING);
        message.setCreatedAt(Instant.now());
        message.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));
        outboxRepository.save(message);
    }

    private String toPayloadJson(Registration registration, EventInventory inventory, String eventType, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventType", eventType);
        payload.put("registrationId", registration.getId());
        payload.put("eventId", registration.getEventId());
        payload.put("eventTitle", inventory.getTitle());
        payload.put("startsAt", inventory.getStartsAt());
        payload.put("venueName", inventory.getVenueName());
        payload.put("attendeeId", registration.getAttendeeId());
        payload.put("attendeeEmail", registration.getAttendeeEmail());
        payload.put("registrationTypeName", registration.getRegistrationTypeNameSnapshot());
        payload.put("status", registration.getStatus().name());
        payload.put("createdAt", registration.getCreatedAt());
        if (registration.getCancelledAt() != null) {
            payload.put("cancelledAt", registration.getCancelledAt());
        }
        if (reason != null) {
            payload.put("reason", reason);
        }
        if (registration.getCheckedInAt() != null) {
            payload.put("checkedInAt", registration.getCheckedInAt());
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Unable to serialize registration outbox payload", ex);
        }
    }

    private String csv(Object value) {
        String text = value == null ? "" : value.toString();
        // A leading = + - @ tab or CR makes spreadsheets run the cell as a formula.
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + "\"";
    }
}
