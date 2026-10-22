package com.pm.registrationservice.service;

import com.pm.registrationservice.config.RegistrationRabbitProperties;
import com.pm.registrationservice.dto.*;
import com.pm.registrationservice.exception.BadRequestException;
import com.pm.registrationservice.exception.ConflictException;
import com.pm.registrationservice.exception.ForbiddenException;
import com.pm.registrationservice.exception.NotFoundException;
import com.pm.registrationservice.model.*;
import com.pm.registrationservice.repository.*;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RegistrationService {
    private final EventInventoryRepository inventoryRepository;
    private final RegistrationRepository registrationRepository;
    private final RegistrationAnswerRepository answerRepository;
    private final RegistrationTypeInventoryRepository typeInventoryRepository;
    private final SurveySubmissionRepository surveySubmissionRepository;
    private final SurveyAnswerRepository surveyAnswerRepository;
    private final RegistrationOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final TicketCodes ticketCodes;
    private final RegistrationRabbitProperties rabbitProperties;

    public RegistrationService(EventInventoryRepository inventoryRepository,
                               RegistrationRepository registrationRepository,
                               RegistrationAnswerRepository answerRepository,
                               RegistrationTypeInventoryRepository typeInventoryRepository,
                               SurveySubmissionRepository surveySubmissionRepository,
                               SurveyAnswerRepository surveyAnswerRepository,
                               RegistrationOutboxRepository outboxRepository,
                               ObjectMapper objectMapper,
                               TicketCodes ticketCodes,
                               RegistrationRabbitProperties rabbitProperties) {
        this.inventoryRepository = inventoryRepository;
        this.registrationRepository = registrationRepository;
        this.answerRepository = answerRepository;
        this.typeInventoryRepository = typeInventoryRepository;
        this.surveySubmissionRepository = surveySubmissionRepository;
        this.surveyAnswerRepository = surveyAnswerRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
        this.ticketCodes = ticketCodes;
        this.rabbitProperties = rabbitProperties;
    }

    @Transactional(readOnly = true)
    public List<RegistrationResponseDTO> listMyRegistrations(UUID attendeeId) {
        return registrationRepository.findByAttendeeIdOrderByCreatedAtDesc(attendeeId)
                .stream()
                .map(registration -> toResponse(registration, findInventory(registration.getEventId())))
                .toList();
    }

    @Transactional
    public RegistrationResponseDTO register(UUID eventId,
                                            UUID attendeeId,
                                            String attendeeEmail,
                                            RegistrationRequestDTO request) {
        validateAnswers(request.answers());
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(eventId)
                .orElseThrow(() -> new NotFoundException("Event inventory not found"));
        var existing = registrationRepository.findByAttendeeIdAndIdempotencyKey(attendeeId, request.idempotencyKey());
        if (existing.isPresent()) {
            if (!existing.get().getEventId().equals(eventId)) {
                throw new ConflictException("Idempotency key was already used for another event");
            }
            return toResponse(existing.get(), inventory);
        }
        if (inventory.getEventStatus() != EventStatus.PUBLISHED) {
            throw new ConflictException("Event is not available for registration");
        }
        if (inventory.getConfirmedCount() >= inventory.getCapacity()) {
            throw new ConflictException("Event is sold out");
        }
        if (registrationRepository.existsByEventIdAndAttendeeIdAndStatus(eventId, attendeeId, RegistrationStatus.CONFIRMED)) {
            throw new ConflictException("Attendee is already registered for this event");
        }

        RegistrationTypeInventory typeInventory = resolveRegistrationType(eventId, request.registrationTypeId());
        Instant now = Instant.now();
        Registration registration = new Registration();
        registration.setEventId(eventId);
        registration.setAttendeeId(attendeeId);
        registration.setAttendeeEmail(attendeeEmail);
        registration.setAttendeeDisplayNameSnapshot(attendeeEmail);
        registration.setRegistrationTypeId(typeInventory == null ? null : typeInventory.getRegistrationTypeId());
        registration.setRegistrationTypeNameSnapshot(typeInventory == null ? null : typeInventory.getName());
        registration.setStatus(RegistrationStatus.CONFIRMED);
        registration.setCheckInStatus(CheckInStatus.NOT_CHECKED_IN);
        registration.setIdempotencyKey(request.idempotencyKey());
        registration.setActiveRegistrationKey(RegistrationStatus.CONFIRMED.name());
        registration.setCreatedAt(now);

        inventory.setConfirmedCount(inventory.getConfirmedCount() + 1);
        inventoryRepository.save(inventory);
        if (typeInventory != null) {
            typeInventory.setConfirmedCount(typeInventory.getConfirmedCount() + 1);
            typeInventoryRepository.save(typeInventory);
        }
        Registration saved = registrationRepository.save(registration);
        saved.setTicketCodeHash(ticketCodes.hash(ticketCodes.codeFor(saved.getId())));
        saved.setTicketCodeIssuedAt(now);
        saveRegistrationAnswers(saved.getId(), request.answers(), now);
        createOutboxMessage(saved, inventory, "RegistrationConfirmed", rabbitProperties.getRegistrationConfirmedRoutingKey());
        return toResponse(saved, inventory);
    }

    @Transactional
    public RegistrationResponseDTO cancel(UUID registrationId, UUID attendeeId) {
        // Lock the event before loading the registration so its status is read under the lock (CAP-13).
        UUID eventId = registrationRepository.findEventIdById(registrationId)
                .orElseThrow(() -> new NotFoundException("Registration not found"));
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(eventId)
                .orElseThrow(() -> new NotFoundException("Event inventory not found"));
        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new NotFoundException("Registration not found"));
        if (!registration.getAttendeeId().equals(attendeeId)) {
            throw new ForbiddenException("Cannot cancel another attendee's registration");
        }
        if (registration.getStatus() == RegistrationStatus.CANCELLED) {
            return toResponse(registration, inventory);
        }
        registration.setStatus(RegistrationStatus.CANCELLED);
        registration.setCancelledAt(Instant.now());
        registration.setActiveRegistrationKey(null);
        inventory.setConfirmedCount(Math.max(0, inventory.getConfirmedCount() - 1));
        inventoryRepository.save(inventory);
        if (registration.getRegistrationTypeId() != null) {
            typeInventoryRepository.findByRegistrationTypeIdForUpdate(registration.getRegistrationTypeId())
                    .ifPresent(type -> {
                        type.setConfirmedCount(Math.max(0, type.getConfirmedCount() - 1));
                        typeInventoryRepository.save(type);
                    });
        }
        Registration saved = registrationRepository.save(registration);
        createOutboxMessage(saved, inventory, "RegistrationCancelled", rabbitProperties.getRegistrationCancelledRoutingKey());
        return toResponse(saved, inventory);
    }

    @Transactional(readOnly = true)
    public List<OrganizerRegistrationResponseDTO> listOrganizerRegistrations(UUID organizerId,
                                                                             UUID eventId,
                                                                             RegistrationStatus status,
                                                                             UUID registrationTypeId,
                                                                             String query,
                                                                             String sort) {
        EventInventory inventory = findOrganizerInventory(organizerId, eventId);
        String normalizedQuery = query == null ? "" : query.toLowerCase(Locale.ROOT);
        return registrationRepository.findByEventIdOrderByCreatedAtDesc(eventId)
                .stream()
                .filter(registration -> status == null || registration.getStatus() == status)
                .filter(registration -> registrationTypeId == null || registrationTypeId.equals(registration.getRegistrationTypeId()))
                .filter(registration -> normalizedQuery.isBlank()
                        || registration.getAttendeeEmail().toLowerCase(Locale.ROOT).contains(normalizedQuery)
                        || registration.getAttendeeDisplayNameSnapshot().toLowerCase(Locale.ROOT).contains(normalizedQuery))
                .sorted(organizerRegistrationComparator(sort))
                .map(registration -> toOrganizerResponse(registration, inventory))
                .toList();
    }

    @Transactional(readOnly = true)
    public OrganizerRegistrationResponseDTO getOrganizerRegistration(UUID organizerId, UUID eventId, UUID registrationId) {
        EventInventory inventory = findOrganizerInventory(organizerId, eventId);
        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new NotFoundException("Registration not found"));
        if (!registration.getEventId().equals(eventId)) {
            throw new NotFoundException("Registration not found");
        }
        return toOrganizerResponse(registration, inventory);
    }

    @Transactional(readOnly = true)
    public String exportOrganizerRegistrations(UUID organizerId, UUID eventId) {
        EventInventory inventory = findOrganizerInventory(organizerId, eventId);
        List<Registration> registrations = registrationRepository.findByEventIdOrderByCreatedAtDesc(eventId);
        StringBuilder csv = new StringBuilder();
        csv.append("registrationId,eventId,attendeeEmail,attendeeDisplayName,registrationType,status,checkInStatus,registeredAt,cancelledAt,checkedInAt,answers\n");
        for (Registration registration : registrations) {
            csv.append(csv(registration.getId()));
            csv.append(',').append(csv(registration.getEventId()));
            csv.append(',').append(csv(registration.getAttendeeEmail()));
            csv.append(',').append(csv(registration.getAttendeeDisplayNameSnapshot()));
            csv.append(',').append(csv(registration.getRegistrationTypeNameSnapshot()));
            csv.append(',').append(csv(registration.getStatus()));
            csv.append(',').append(csv(registration.getCheckInStatus()));
            csv.append(',').append(csv(registration.getCreatedAt()));
            csv.append(',').append(csv(registration.getCancelledAt()));
            csv.append(',').append(csv(registration.getCheckedInAt()));
            csv.append(',').append(csv(answerSummary(registration.getId())));
            csv.append('\n');
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public TicketResponseDTO getTicket(UUID registrationId, UUID attendeeId) {
        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new NotFoundException("Registration not found"));
        if (!registration.getAttendeeId().equals(attendeeId)) {
            throw new ForbiddenException("Cannot view another attendee's ticket");
        }
        if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
            throw new ConflictException("Only confirmed registrations have tickets");
        }
        return new TicketResponseDTO(
                registration.getId(),
                registration.getEventId(),
                ticketCodes.codeFor(registration.getId()),
                registration.getTicketCodeIssuedAt()
        );
    }

    /** Recomputes every confirmed ticket hash, covering rows from before derived codes and a changed secret. */
    // ponytail: rewrites all CONFIRMED rows at each boot; move to a one-off job once that gets slow.
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recomputeTicketHashes() {
        for (Registration registration : registrationRepository.findByStatus(RegistrationStatus.CONFIRMED)) {
            registration.setTicketCodeHash(ticketCodes.hash(ticketCodes.codeFor(registration.getId())));
            registration.setTicketCodeIssuedAt(registration.getCreatedAt());
        }
    }

    @Transactional
    public CheckInResponseDTO checkIn(UUID organizerId, UUID eventId, CheckInRequestDTO request) {
        // Lock the event first, as cancel does, so the status check below cannot race a cancel (CAP-2).
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(eventId)
                .orElseThrow(() -> new NotFoundException("Event inventory not found"));
        requireOwner(inventory, organizerId);
        Registration registration = registrationRepository.findByEventIdAndTicketCodeHash(eventId, ticketCodes.hash(request.ticketCode()))
                .orElseThrow(() -> new NotFoundException("Registration not found for ticket code"));
        if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
            throw new ConflictException("Cancelled registrations cannot be checked in");
        }
        boolean firstCheckIn = registrationRepository.markCheckedIn(registration.getId(), organizerId, Instant.now()) == 1;
        registration = registrationRepository.findById(registration.getId())
                .orElseThrow(() -> new NotFoundException("Registration not found for ticket code"));
        if (firstCheckIn) {
            createOutboxMessage(registration, inventory, "CheckInCompleted", rabbitProperties.getCheckInCompletedRoutingKey());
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
        List<Registration> registrations = registrationRepository.findByEventIdOrderByCreatedAtDesc(eventId);
        long confirmed = registrations.stream().filter(registration -> registration.getStatus() == RegistrationStatus.CONFIRMED).count();
        long cancelled = registrations.stream().filter(registration -> registration.getStatus() == RegistrationStatus.CANCELLED).count();
        long checkIns = registrations.stream().filter(registration -> registration.getCheckInStatus() == CheckInStatus.CHECKED_IN).count();
        Map<String, Long> byType = registrations.stream()
                .filter(registration -> registration.getStatus() == RegistrationStatus.CONFIRMED)
                .filter(registration -> registration.getRegistrationTypeNameSnapshot() != null)
                .collect(Collectors.groupingBy(Registration::getRegistrationTypeNameSnapshot, LinkedHashMap::new, Collectors.counting()));
        return new EventAnalyticsResponseDTO(
                inventory.getCapacity(),
                confirmed,
                cancelled,
                Math.max(0, inventory.getCapacity() - confirmed),
                checkIns,
                Math.max(0, confirmed - checkIns),
                byType.entrySet().stream().map(entry -> new RegistrationTypeBreakdownDTO(entry.getKey(), entry.getValue())).toList()
        );
    }

    @Transactional
    public SurveySubmissionResponseDTO submitSurvey(UUID eventId,
                                                    UUID surveyId,
                                                    UUID attendeeId,
                                                    SurveySubmissionRequestDTO request) {
        registrationRepository.findFirstByEventIdAndAttendeeIdAndStatus(eventId, attendeeId, RegistrationStatus.CONFIRMED)
                .orElseThrow(() -> new ForbiddenException("Only confirmed attendees can submit this survey"));
        if (surveySubmissionRepository.existsBySurveyIdAndAttendeeId(surveyId, attendeeId)) {
            throw new ConflictException("Survey already submitted");
        }
        validateSurveyAnswers(request.answers());
        SurveySubmission submission = new SurveySubmission();
        submission.setSurveyId(surveyId);
        submission.setEventId(eventId);
        submission.setAttendeeId(attendeeId);
        submission.setSubmittedAt(Instant.now());
        SurveySubmission saved = surveySubmissionRepository.save(submission);
        saveSurveyAnswers(saved.getId(), request.answers());
        return toSurveySubmissionResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<SurveySubmissionResponseDTO> listSurveyResponses(UUID organizerId, UUID eventId, UUID surveyId) {
        findOrganizerInventory(organizerId, eventId);
        return surveySubmissionRepository.findByEventIdAndSurveyIdOrderBySubmittedAtDesc(eventId, surveyId)
                .stream()
                .map(this::toSurveySubmissionResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationOutboxMessage> listPendingOutboxMessages() {
        return outboxRepository.findByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING);
    }

    private RegistrationTypeInventory resolveRegistrationType(UUID eventId, UUID registrationTypeId) {
        if (registrationTypeId == null) {
            if (typeInventoryRepository.existsByEventIdAndActiveTrue(eventId)) {
                throw new BadRequestException("Registration type is required");
            }
            return null;
        }
        RegistrationTypeInventory typeInventory = typeInventoryRepository.findByRegistrationTypeIdForUpdate(registrationTypeId)
                .orElseThrow(() -> new NotFoundException("Registration type inventory not found"));
        if (!typeInventory.getEventId().equals(eventId) || !typeInventory.isActive()) {
            throw new ConflictException("Registration type is not available");
        }
        if (typeInventory.getConfirmedCount() >= typeInventory.getCapacity()) {
            throw new ConflictException("Registration type is sold out");
        }
        return typeInventory;
    }

    private EventInventory findInventory(UUID eventId) {
        return inventoryRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Event inventory not found"));
    }

    private EventInventory findOrganizerInventory(UUID organizerId, UUID eventId) {
        EventInventory inventory = findInventory(eventId);
        requireOwner(inventory, organizerId);
        return inventory;
    }

    private void requireOwner(EventInventory inventory, UUID organizerId) {
        if (inventory.getOrganizerId() == null || !inventory.getOrganizerId().equals(organizerId)) {
            throw new ForbiddenException("Organizer does not own this event");
        }
    }

    private void validateAnswers(List<RegistrationAnswerDTO> answers) {
        requireUniqueQuestionIds(answers, RegistrationAnswerDTO::questionId, "answer");
    }

    private void validateSurveyAnswers(List<SurveyAnswerDTO> answers) {
        requireUniqueQuestionIds(answers, SurveyAnswerDTO::questionId, "survey");
    }

    private <T> void requireUniqueQuestionIds(List<T> answers, Function<T, UUID> questionId, String label) {
        if (answers == null) {
            return;
        }
        Set<UUID> seen = new HashSet<>();
        for (T answer : answers) {
            UUID id = questionId.apply(answer);
            if (id == null) {
                throw new BadRequestException("Question id is required");
            }
            if (!seen.add(id)) {
                throw new BadRequestException("Duplicate " + label + " question id");
            }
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
                answerRepository.findByRegistrationId(registration.getId()).stream().map(this::toAnswerDTO).toList()
        );
    }

    private OrganizerRegistrationResponseDTO toOrganizerResponse(Registration registration, EventInventory inventory) {
        return new OrganizerRegistrationResponseDTO(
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
                answerRepository.findByRegistrationId(registration.getId()).stream().map(this::toAnswerDTO).toList()
        );
    }

    private RegistrationAnswerDTO toAnswerDTO(RegistrationAnswer answer) {
        return new RegistrationAnswerDTO(answer.getQuestionId(), answer.getAnswerText());
    }

    private SurveySubmissionResponseDTO toSurveySubmissionResponse(SurveySubmission submission) {
        return new SurveySubmissionResponseDTO(
                submission.getId(),
                submission.getSurveyId(),
                submission.getEventId(),
                submission.getAttendeeId(),
                submission.getSubmittedAt(),
                surveyAnswerRepository.findBySubmissionId(submission.getId()).stream().map(this::toSurveyAnswerDTO).toList()
        );
    }

    private SurveyAnswerDTO toSurveyAnswerDTO(SurveyAnswer answer) {
        return new SurveyAnswerDTO(answer.getQuestionId(), answer.getAnswerText(), answer.getRatingValue());
    }

    private String answerSummary(UUID registrationId) {
        return answerRepository.findByRegistrationId(registrationId)
                .stream()
                .map(answer -> answer.getQuestionId() + "=" + answer.getAnswerText())
                .collect(Collectors.joining("; "));
    }

    private void createOutboxMessage(Registration registration, EventInventory inventory, String eventType, String routingKey) {
        RegistrationOutboxMessage message = new RegistrationOutboxMessage();
        message.setAggregateId(registration.getId());
        message.setEventType(eventType);
        message.setRoutingKey(routingKey);
        message.setPayloadJson(toPayloadJson(registration, inventory, eventType));
        message.setStatus(OutboxStatus.PENDING);
        message.setCreatedAt(Instant.now());
        outboxRepository.save(message);
    }

    private String toPayloadJson(Registration registration, EventInventory inventory, String eventType) {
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

    private Comparator<Registration> organizerRegistrationComparator(String sort) {
        String normalizedSort = sort == null || sort.isBlank() ? "createdAtDesc" : sort;
        Comparator<Registration> emailComparator = Comparator.comparing(
                Registration::getAttendeeEmail,
                String.CASE_INSENSITIVE_ORDER
        );
        return switch (normalizedSort) {
            case "createdAtAsc" -> Comparator.comparing(Registration::getCreatedAt);
            case "createdAtDesc" -> Comparator.comparing(Registration::getCreatedAt).reversed();
            case "emailAsc" -> emailComparator;
            case "emailDesc" -> emailComparator.reversed();
            case "statusAsc" -> Comparator.comparing(registration -> registration.getStatus().name());
            case "statusDesc" -> Comparator.comparing((Registration registration) -> registration.getStatus().name()).reversed();
            default -> throw new BadRequestException("Registration sort is invalid");
        };
    }
}
