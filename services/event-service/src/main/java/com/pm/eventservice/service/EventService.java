package com.pm.eventservice.service;

import com.pm.eventservice.dto.*;
import com.pm.eventservice.mapper.EventMapper;
import com.pm.eventservice.model.*;
import com.pm.eventservice.repository.*;
import com.pm.eventservice.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.pm.eventservice.config.EventRabbitConfig.EVENT_CANCELLED_ROUTING_KEY;
import static com.pm.eventservice.config.EventRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY;
import static com.pm.eventservice.config.EventRabbitConfig.SURVEY_PUBLISHED_ROUTING_KEY;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
public class EventService {
    private final EventRepository eventRepository;
    private final EventOutboxRepository outboxRepository;
    private final RegistrationQuestionRepository questionRepository;
    private final RegistrationTypeRepository typeRepository;
    private final SpeakerRepository speakerRepository;
    private final EventSessionRepository sessionRepository;
    private final SessionSpeakerRepository sessionSpeakerRepository;
    private final SurveyRepository surveyRepository;
    private final SurveyQuestionRepository surveyQuestionRepository;
    private final ObjectMapper objectMapper;

    public EventService(EventRepository eventRepository,
                        EventOutboxRepository outboxRepository,
                        RegistrationQuestionRepository questionRepository,
                        RegistrationTypeRepository typeRepository,
                        SpeakerRepository speakerRepository,
                        EventSessionRepository sessionRepository,
                        SessionSpeakerRepository sessionSpeakerRepository,
                        SurveyRepository surveyRepository,
                        SurveyQuestionRepository surveyQuestionRepository,
                        ObjectMapper objectMapper) {
        this.eventRepository = eventRepository;
        this.outboxRepository = outboxRepository;
        this.questionRepository = questionRepository;
        this.typeRepository = typeRepository;
        this.speakerRepository = speakerRepository;
        this.sessionRepository = sessionRepository;
        this.sessionSpeakerRepository = sessionSpeakerRepository;
        this.surveyRepository = surveyRepository;
        this.surveyQuestionRepository = surveyQuestionRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<EventSummaryResponseDTO> listPublishedEvents() {
        return eventRepository.findByStatusAndEndsAtAfterOrderByStartsAtAsc(EventStatus.PUBLISHED, Instant.now())
                .stream()
                .map(EventMapper::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public EventDetailResponseDTO getPublishedEvent(UUID eventId) {
        return EventMapper.toDetail(requirePublishedEvent(eventId));
    }

    @Transactional(readOnly = true)
    public List<EventSummaryResponseDTO> listOrganizerEvents(UUID organizerId) {
        return eventRepository.findByOrganizerIdOrderByStartsAtAsc(organizerId)
                .stream()
                .map(EventMapper::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public EventDetailResponseDTO getOrganizerEvent(UUID organizerId, UUID eventId) {
        return EventMapper.toDetail(findOwnedEvent(organizerId, eventId));
    }

    @Transactional
    public EventDetailResponseDTO createDraft(UUID organizerId, EventRequestDTO request) {
        validateEventRequest(request.startsAt(), request.endsAt(), request.timezone());
        Event event = new Event();
        event.setOrganizerId(organizerId);
        applyEventRequest(event, request);
        event.setStatus(EventStatus.DRAFT);
        return flushedDetail(eventRepository.save(event));
    }

    @Transactional
    public EventDetailResponseDTO updateDraft(UUID organizerId, UUID eventId, EventRequestDTO request) {
        validateEventRequest(request.startsAt(), request.endsAt(), request.timezone());
        Event event = findOwnedEvent(organizerId, eventId);
        if (event.getStatus() != EventStatus.DRAFT) {
            throw new ResponseStatusException(CONFLICT, "Only draft events can be updated");
        }
        applyEventRequest(event, request);
        return flushedDetail(event);
    }

    @Transactional
    public EventDetailResponseDTO publish(UUID organizerId, UUID eventId) {
        Event event = lockOwnedEvent(organizerId, eventId);
        if (event.getStatus() != EventStatus.DRAFT) {
            throw new ResponseStatusException(CONFLICT, "Only draft events can be published");
        }
        if (!event.getStartsAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(CONFLICT, "Events that have already started cannot be published");
        }
        event.setStatus(EventStatus.PUBLISHED);
        createOutboxMessage(event, "EventPublished", EVENT_PUBLISHED_ROUTING_KEY);
        // Written after EventPublished so registration-service never sees a survey for an unknown event (CAP-18).
        surveyRepository.findFirstByEventIdAndStatusOrderByCreatedAtDesc(eventId, SurveyStatus.ACTIVE)
                .ifPresent(this::createSurveyPublishedMessage);
        return flushedDetail(event);
    }

    @Transactional
    public EventDetailResponseDTO cancel(UUID organizerId, UUID eventId) {
        Event event = lockOwnedEvent(organizerId, eventId);
        EventStatus previousStatus = event.getStatus();
        if (previousStatus == EventStatus.CANCELLED) {
            return EventMapper.toDetail(event);
        }
        event.setStatus(EventStatus.CANCELLED);
        // A draft was never announced, so no other service has anything to cancel.
        if (previousStatus == EventStatus.PUBLISHED) {
            createOutboxMessage(event, "EventCancelled", EVENT_CANCELLED_ROUTING_KEY);
        }
        return flushedDetail(event);
    }

    // Flush so Hibernate fills createdAt/updatedAt before the response reads them.
    private EventDetailResponseDTO flushedDetail(Event event) {
        eventRepository.flush();
        return EventMapper.toDetail(event);
    }

    @Transactional(readOnly = true)
    public List<RegistrationQuestionResponseDTO> listOrganizerQuestions(UUID organizerId, UUID eventId) {
        findOwnedEvent(organizerId, eventId);
        return questionRepository.findByEventIdOrderBySortOrderAsc(eventId).stream().map(this::toQuestionResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationQuestionResponseDTO> listPublicQuestions(UUID eventId) {
        requirePublishedEvent(eventId);
        return questionRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(eventId).stream().map(this::toQuestionResponse).toList();
    }

    @Transactional
    public RegistrationQuestionResponseDTO createQuestion(UUID organizerId, UUID eventId, RegistrationQuestionRequestDTO request) {
        findEditableOwnedEvent(organizerId, eventId);
        RegistrationQuestion question = new RegistrationQuestion();
        question.setEventId(eventId);
        applyQuestionRequest(question, request);
        return toQuestionResponse(questionRepository.save(question));
    }

    @Transactional
    public RegistrationQuestionResponseDTO updateQuestion(UUID organizerId, UUID eventId, UUID questionId, RegistrationQuestionRequestDTO request) {
        findEditableOwnedEvent(organizerId, eventId);
        RegistrationQuestion question = findQuestion(eventId, questionId);
        applyQuestionRequest(question, request);
        return toQuestionResponse(question);
    }

    @Transactional
    public void deactivateQuestion(UUID organizerId, UUID eventId, UUID questionId) {
        findEditableOwnedEvent(organizerId, eventId);
        RegistrationQuestion question = findQuestion(eventId, questionId);
        question.setActive(false);
    }

    @Transactional(readOnly = true)
    public List<RegistrationTypeResponseDTO> listOrganizerTypes(UUID organizerId, UUID eventId) {
        findOwnedEvent(organizerId, eventId);
        return typeRepository.findByEventIdOrderBySortOrderAsc(eventId).stream().map(this::toTypeResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationTypeResponseDTO> listPublicTypes(UUID eventId) {
        requirePublishedEvent(eventId);
        return typeRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(eventId).stream().map(this::toTypeResponse).toList();
    }

    @Transactional
    public RegistrationTypeResponseDTO createType(UUID organizerId, UUID eventId, RegistrationTypeRequestDTO request) {
        findEditableOwnedEvent(organizerId, eventId);
        RegistrationType type = new RegistrationType();
        type.setEventId(eventId);
        applyTypeRequest(type, request);
        return toTypeResponse(typeRepository.save(type));
    }

    @Transactional
    public RegistrationTypeResponseDTO updateType(UUID organizerId, UUID eventId, UUID typeId, RegistrationTypeRequestDTO request) {
        findEditableOwnedEvent(organizerId, eventId);
        RegistrationType type = findType(eventId, typeId);
        applyTypeRequest(type, request);
        return toTypeResponse(type);
    }

    @Transactional
    public void deactivateType(UUID organizerId, UUID eventId, UUID typeId) {
        findEditableOwnedEvent(organizerId, eventId);
        RegistrationType type = findType(eventId, typeId);
        type.setActive(false);
    }

    @Transactional(readOnly = true)
    public List<SpeakerResponseDTO> listOrganizerSpeakers(UUID organizerId, UUID eventId) {
        findOwnedEvent(organizerId, eventId);
        return speakerRepository.findByEventIdOrderByNameAsc(eventId).stream().map(this::toSpeakerResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<SpeakerResponseDTO> listPublicSpeakers(UUID eventId) {
        requirePublishedEvent(eventId);
        return speakerRepository.findByEventIdOrderByNameAsc(eventId).stream().map(this::toSpeakerResponse).toList();
    }

    @Transactional
    public SpeakerResponseDTO createSpeaker(UUID organizerId, UUID eventId, SpeakerRequestDTO request) {
        findWritableOwnedEvent(organizerId, eventId);
        Speaker speaker = new Speaker();
        speaker.setEventId(eventId);
        applySpeakerRequest(speaker, request);
        return toSpeakerResponse(speakerRepository.save(speaker));
    }

    @Transactional
    public SpeakerResponseDTO updateSpeaker(UUID organizerId, UUID eventId, UUID speakerId, SpeakerRequestDTO request) {
        findWritableOwnedEvent(organizerId, eventId);
        Speaker speaker = findSpeaker(eventId, speakerId);
        applySpeakerRequest(speaker, request);
        return toSpeakerResponse(speaker);
    }

    @Transactional
    public void deleteSpeaker(UUID organizerId, UUID eventId, UUID speakerId) {
        findWritableOwnedEvent(organizerId, eventId);
        Speaker speaker = findSpeaker(eventId, speakerId);
        sessionSpeakerRepository.deleteBySpeakerId(speaker.getId());
        speakerRepository.delete(speaker);
    }

    @Transactional(readOnly = true)
    public List<SessionResponseDTO> listOrganizerSessions(UUID organizerId, UUID eventId) {
        findOwnedEvent(organizerId, eventId);
        return toSessionResponses(sessionRepository.findByEventIdOrderByStartsAtAsc(eventId));
    }

    @Transactional(readOnly = true)
    public List<SessionResponseDTO> listPublicSessions(UUID eventId) {
        requirePublishedEvent(eventId);
        return toSessionResponses(sessionRepository.findByEventIdAndStatusOrderByStartsAtAsc(eventId, SessionStatus.PUBLISHED));
    }

    @Transactional
    public SessionResponseDTO createSession(UUID organizerId, UUID eventId, SessionRequestDTO request) {
        Event event = findWritableOwnedEvent(organizerId, eventId);
        validateSessionRequest(event, request);
        EventSession session = new EventSession();
        session.setEventId(eventId);
        applySessionRequest(session, request);
        EventSession saved = sessionRepository.save(session);
        replaceSessionSpeakers(eventId, saved.getId(), request.speakerIds());
        return toSessionResponse(saved);
    }

    @Transactional
    public SessionResponseDTO updateSession(UUID organizerId, UUID eventId, UUID sessionId, SessionRequestDTO request) {
        Event event = findWritableOwnedEvent(organizerId, eventId);
        validateSessionRequest(event, request);
        EventSession session = findSession(eventId, sessionId);
        applySessionRequest(session, request);
        replaceSessionSpeakers(eventId, sessionId, request.speakerIds());
        return toSessionResponse(session);
    }

    @Transactional
    public void deleteSession(UUID organizerId, UUID eventId, UUID sessionId) {
        findWritableOwnedEvent(organizerId, eventId);
        EventSession session = findSession(eventId, sessionId);
        sessionSpeakerRepository.deleteBySessionId(session.getId());
        sessionRepository.delete(session);
    }

    @Transactional(readOnly = true)
    public List<SurveyResponseDTO> listOrganizerSurveys(UUID organizerId, UUID eventId) {
        findOwnedEvent(organizerId, eventId);
        return toSurveyResponses(surveyRepository.findByEventIdOrderByCreatedAtDesc(eventId));
    }

    @Transactional(readOnly = true)
    public SurveyResponseDTO getActiveSurvey(UUID eventId) {
        requirePublishedEvent(eventId);
        return surveyRepository.findFirstByEventIdAndStatusOrderByCreatedAtDesc(eventId, SurveyStatus.ACTIVE)
                .map(this::toSurveyResponse)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Active survey not found"));
    }

    @Transactional
    public SurveyResponseDTO createSurvey(UUID organizerId, UUID eventId, SurveyRequestDTO request) {
        Event event = findWritableOwnedEvent(organizerId, eventId);
        Survey survey = new Survey();
        survey.setEventId(eventId);
        survey.setTitle(request.title());
        survey.setStatus(SurveyStatus.ACTIVE);
        Survey saved = surveyRepository.save(survey);
        saveSurveyQuestions(saved.getId(), request.questions());
        // A draft's survey is announced on publish instead.
        if (event.getStatus() == EventStatus.PUBLISHED) {
            createSurveyPublishedMessage(saved);
        }
        return toSurveyResponse(saved);
    }

    private Event findEvent(UUID eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> eventNotFound(eventId));
    }

    private static ResponseStatusException eventNotFound(UUID eventId) {
        return new ResponseStatusException(NOT_FOUND, "Event not found with id " + eventId);
    }

    private Event findOwnedEvent(UUID organizerId, UUID eventId) {
        return requireOwner(organizerId, findEvent(eventId));
    }

    private Event lockOwnedEvent(UUID organizerId, UUID eventId) {
        Event event = eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> eventNotFound(eventId));
        return requireOwner(organizerId, event);
    }

    private Event requireOwner(UUID organizerId, Event event) {
        if (!event.getOrganizerId().equals(organizerId)) {
            throw new ResponseStatusException(FORBIDDEN, "Organizer does not own this event");
        }
        return event;
    }

    private Event findEditableOwnedEvent(UUID organizerId, UUID eventId) {
        Event event = lockOwnedEvent(organizerId, eventId);
        if (event.getStatus() != EventStatus.DRAFT) {
            throw new ResponseStatusException(CONFLICT, "This event setup can only be changed while the event is a draft");
        }
        return event;
    }

    // Locked so a concurrent cancel cannot slip in between this check and the write.
    private Event findWritableOwnedEvent(UUID organizerId, UUID eventId) {
        Event event = lockOwnedEvent(organizerId, eventId);
        if (event.getStatus() == EventStatus.CANCELLED) {
            throw new ResponseStatusException(CONFLICT, "Cancelled events cannot be changed");
        }
        return event;
    }

    private Event requirePublishedEvent(UUID eventId) {
        Event event = findEvent(eventId);
        if (event.getStatus() != EventStatus.PUBLISHED) {
            throw new ResponseStatusException(NOT_FOUND, "Published event not found with id " + eventId);
        }
        return event;
    }

    private RegistrationQuestion findQuestion(UUID eventId, UUID questionId) {
        return questionRepository.findByIdAndEventId(questionId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration question not found"));
    }

    private RegistrationType findType(UUID eventId, UUID typeId) {
        return typeRepository.findByIdAndEventId(typeId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration type not found"));
    }

    private Speaker findSpeaker(UUID eventId, UUID speakerId) {
        return speakerRepository.findByIdAndEventId(speakerId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Speaker not found"));
    }

    private EventSession findSession(UUID eventId, UUID sessionId) {
        return sessionRepository.findByIdAndEventId(sessionId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Session not found"));
    }

    private void applyEventRequest(Event event, EventRequestDTO request) {
        event.setTitle(request.title());
        event.setDescription(request.description());
        event.setEventFormat(request.eventFormat());
        event.setCategory(request.category());
        event.setBannerImageUrl(blankToNull(request.bannerImageUrl()));
        event.setVenueName(request.venueName());
        event.setVenueCity(request.venueCity());
        event.setVenueAddress(request.venueAddress());
        event.setTimezone(request.timezone());
        event.setStartsAt(request.startsAt());
        event.setEndsAt(request.endsAt());
        event.setCapacity(request.capacity());
    }

    private void validateEventRequest(Instant startsAt, Instant endsAt, String timezone) {
        if (!endsAt.isAfter(startsAt)) {
            throw new ResponseStatusException(BAD_REQUEST, "End time must be after start time");
        }
        try {
            ZoneId.of(timezone);
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(BAD_REQUEST, "Timezone is invalid");
        }
    }

    private void applyQuestionRequest(RegistrationQuestion question, RegistrationQuestionRequestDTO request) {
        question.setQuestionText(request.questionText());
        question.setQuestionType(request.questionType());
        question.setRequired(request.required());
        question.setSortOrder(request.sortOrder());
        question.setActive(request.active());
    }

    private void applyTypeRequest(RegistrationType type, RegistrationTypeRequestDTO request) {
        type.setName(request.name());
        type.setDescription(request.description());
        type.setCapacity(request.capacity());
        type.setActive(request.active());
        type.setSortOrder(request.sortOrder());
    }

    private void applySpeakerRequest(Speaker speaker, SpeakerRequestDTO request) {
        speaker.setName(request.name());
        speaker.setTitle(request.title());
        speaker.setOrganization(request.organization());
        speaker.setBio(request.bio());
        speaker.setPhotoUrl(blankToNull(request.photoUrl()));
    }

    private void applySessionRequest(EventSession session, SessionRequestDTO request) {
        session.setTitle(request.title());
        session.setDescription(request.description());
        session.setStartsAt(request.startsAt());
        session.setEndsAt(request.endsAt());
        session.setRoomName(request.roomName());
        session.setCapacity(request.capacity());
        session.setStatus(request.status());
    }

    private void validateSessionRequest(Event event, SessionRequestDTO request) {
        if (request.endsAt() == null || request.startsAt() == null || !request.endsAt().isAfter(request.startsAt())) {
            throw new ResponseStatusException(BAD_REQUEST, "Session end time must be after start time");
        }
        if (request.startsAt().isBefore(event.getStartsAt()) || request.endsAt().isAfter(event.getEndsAt())) {
            throw new ResponseStatusException(BAD_REQUEST, "Session must be inside event time range");
        }
    }

    private void replaceSessionSpeakers(UUID eventId, UUID sessionId, List<UUID> speakerIds) {
        sessionSpeakerRepository.deleteBySessionId(sessionId);
        if (speakerIds == null || speakerIds.isEmpty()) {
            return;
        }
        List<Speaker> speakers = speakerRepository.findAllById(new LinkedHashSet<>(speakerIds));
        Set<UUID> found = speakers.stream()
                .filter(speaker -> speaker.getEventId().equals(eventId))
                .map(Speaker::getId)
                .collect(Collectors.toSet());
        if (!found.containsAll(new LinkedHashSet<>(speakerIds))) {
            throw new ResponseStatusException(BAD_REQUEST, "Every session speaker must belong to the event");
        }
        for (UUID speakerId : new LinkedHashSet<>(speakerIds)) {
            SessionSpeaker link = new SessionSpeaker();
            link.setSessionId(sessionId);
            link.setSpeakerId(speakerId);
            sessionSpeakerRepository.save(link);
        }
    }

    private void saveSurveyQuestions(UUID surveyId, List<SurveyQuestionRequestDTO> requests) {
        for (SurveyQuestionRequestDTO request : requests) {
            SurveyQuestion question = new SurveyQuestion();
            question.setSurveyId(surveyId);
            question.setQuestionText(request.questionText());
            question.setQuestionType(request.questionType());
            question.setRequired(request.required());
            question.setSortOrder(request.sortOrder());
            surveyQuestionRepository.save(question);
        }
    }

    private RegistrationQuestionResponseDTO toQuestionResponse(RegistrationQuestion question) {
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

    private RegistrationTypeResponseDTO toTypeResponse(RegistrationType type) {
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

    private SpeakerResponseDTO toSpeakerResponse(Speaker speaker) {
        return new SpeakerResponseDTO(
                speaker.getId(),
                speaker.getEventId(),
                speaker.getName(),
                speaker.getTitle(),
                speaker.getOrganization(),
                speaker.getBio(),
                speaker.getPhotoUrl()
        );
    }

    private SessionResponseDTO toSessionResponse(EventSession session) {
        return toSessionResponses(List.of(session)).getFirst();
    }

    // Two queries for the whole list: every session's speaker links, then every linked speaker.
    private List<SessionResponseDTO> toSessionResponses(List<EventSession> sessions) {
        List<SessionSpeaker> links = sessionSpeakerRepository.findBySessionIdIn(sessions.stream().map(EventSession::getId).toList());
        Map<UUID, Speaker> speakers = speakerRepository.findAllById(links.stream().map(SessionSpeaker::getSpeakerId).toList())
                .stream()
                .collect(Collectors.toMap(Speaker::getId, Function.identity()));
        Map<UUID, List<SpeakerResponseDTO>> speakersBySession = links.stream()
                .filter(link -> speakers.containsKey(link.getSpeakerId()))
                .collect(Collectors.groupingBy(SessionSpeaker::getSessionId,
                        Collectors.mapping(link -> toSpeakerResponse(speakers.get(link.getSpeakerId())), Collectors.toList())));
        return sessions.stream()
                .map(session -> toSessionResponse(session, speakersBySession.getOrDefault(session.getId(), List.of())))
                .toList();
    }

    private SessionResponseDTO toSessionResponse(EventSession session, List<SpeakerResponseDTO> speakerResponses) {
        return new SessionResponseDTO(
                session.getId(),
                session.getEventId(),
                session.getTitle(),
                session.getDescription(),
                session.getStartsAt(),
                session.getEndsAt(),
                session.getRoomName(),
                session.getCapacity(),
                session.getStatus(),
                speakerResponses
        );
    }

    private SurveyResponseDTO toSurveyResponse(Survey survey) {
        return toSurveyResponses(List.of(survey)).getFirst();
    }

    private List<SurveyResponseDTO> toSurveyResponses(List<Survey> surveys) {
        Map<UUID, List<SurveyQuestionResponseDTO>> questionsBySurvey = surveyQuestionRepository
                .findBySurveyIdInOrderBySortOrderAsc(surveys.stream().map(Survey::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(SurveyQuestion::getSurveyId,
                        Collectors.mapping(this::toSurveyQuestionResponse, Collectors.toList())));
        return surveys.stream()
                .map(survey -> new SurveyResponseDTO(
                        survey.getId(),
                        survey.getEventId(),
                        survey.getTitle(),
                        survey.getStatus(),
                        questionsBySurvey.getOrDefault(survey.getId(), List.of())))
                .toList();
    }

    private SurveyQuestionResponseDTO toSurveyQuestionResponse(SurveyQuestion question) {
        return new SurveyQuestionResponseDTO(
                question.getId(),
                question.getSurveyId(),
                question.getQuestionText(),
                question.getQuestionType(),
                question.isRequired(),
                question.getSortOrder()
        );
    }

    private void createOutboxMessage(Event event, String eventType, String routingKey) {
        saveOutboxMessage(event.getId(), eventType, routingKey, toEventPayload(event, eventType));
    }

    private void createSurveyPublishedMessage(Survey survey) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventType", "SurveyPublished");
        payload.put("eventId", survey.getEventId());
        payload.put("surveyId", survey.getId());
        payload.put("questions", surveyQuestionRepository.findBySurveyIdInOrderBySortOrderAsc(List.of(survey.getId())).stream()
                .map(question -> Map.of(
                        "questionId", question.getId(),
                        "required", question.isRequired(),
                        "questionType", question.getQuestionType().name()
                ))
                .toList());
        saveOutboxMessage(survey.getEventId(), "SurveyPublished", SURVEY_PUBLISHED_ROUTING_KEY, payload);
    }

    private void saveOutboxMessage(UUID aggregateId, String eventType, String routingKey, Map<String, Object> payload) {
        EventOutboxMessage message = new EventOutboxMessage();
        message.setAggregateId(aggregateId);
        message.setEventType(eventType);
        message.setRoutingKey(routingKey);
        message.setPayloadJson(toJson(payload));
        message.setStatus(OutboxStatus.PENDING);
        message.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));
        outboxRepository.save(message);
    }

    private Map<String, Object> toEventPayload(Event event, String eventType) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventType", eventType);
        payload.put("eventId", event.getId());
        payload.put("organizerId", event.getOrganizerId());
        payload.put("title", event.getTitle());
        payload.put("startsAt", event.getStartsAt());
        payload.put("capacity", event.getCapacity());
        payload.put("status", event.getStatus().name());
        payload.put("eventFormat", event.getEventFormat().name());
        payload.put("venueName", event.getVenueName());
        payload.put("timezone", event.getTimezone());
        payload.put("registrationTypes", typeRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(event.getId()).stream()
                .map(type -> Map.of(
                        "registrationTypeId", type.getId(),
                        "name", type.getName(),
                        "capacity", type.getCapacity(),
                        "active", type.isActive()
                ))
                .toList());
        payload.put("registrationQuestions", questionRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(event.getId()).stream()
                .map(question -> Map.of(
                        "questionId", question.getId(),
                        "required", question.isRequired()
                ))
                .toList());
        return payload;
    }

    private String toJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Unable to serialize event outbox payload", ex);
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
