package com.pm.eventservice.service;

import com.pm.eventservice.dto.SessionRequestDTO;
import com.pm.eventservice.dto.SessionResponseDTO;
import com.pm.eventservice.dto.SpeakerRequestDTO;
import com.pm.eventservice.dto.SpeakerResponseDTO;
import com.pm.eventservice.mapper.EventMapper;
import com.pm.eventservice.model.Event;
import com.pm.eventservice.model.EventSession;
import com.pm.eventservice.model.SessionSpeaker;
import com.pm.eventservice.model.SessionStatus;
import com.pm.eventservice.model.Speaker;
import com.pm.eventservice.repository.EventSessionRepository;
import com.pm.eventservice.repository.SessionSpeakerRepository;
import com.pm.eventservice.repository.SpeakerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Speakers and sessions (the agenda); editable until the event is cancelled. */
@Service
public class EventAgendaService {
    private final SpeakerRepository speakerRepository;
    private final EventSessionRepository sessionRepository;
    private final SessionSpeakerRepository sessionSpeakerRepository;
    private final EventAccess access;

    EventAgendaService(SpeakerRepository speakerRepository,
                       EventSessionRepository sessionRepository,
                       SessionSpeakerRepository sessionSpeakerRepository,
                       EventAccess access) {
        this.speakerRepository = speakerRepository;
        this.sessionRepository = sessionRepository;
        this.sessionSpeakerRepository = sessionSpeakerRepository;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<SpeakerResponseDTO> listOrganizerSpeakers(UUID organizerId, UUID eventId) {
        access.findOwnedEvent(organizerId, eventId);
        return speakerRepository.findByEventIdOrderByNameAsc(eventId).stream().map(EventMapper::toSpeaker).toList();
    }

    @Transactional(readOnly = true)
    public List<SpeakerResponseDTO> listPublicSpeakers(UUID eventId) {
        access.requirePublishedEvent(eventId);
        return speakerRepository.findByEventIdOrderByNameAsc(eventId).stream().map(EventMapper::toSpeaker).toList();
    }

    @Transactional
    public SpeakerResponseDTO createSpeaker(UUID organizerId, UUID eventId, SpeakerRequestDTO request) {
        access.findWritableOwnedEvent(organizerId, eventId);
        Speaker speaker = new Speaker();
        speaker.setEventId(eventId);
        applySpeakerRequest(speaker, request);
        return EventMapper.toSpeaker(speakerRepository.save(speaker));
    }

    @Transactional
    public SpeakerResponseDTO updateSpeaker(UUID organizerId, UUID eventId, UUID speakerId, SpeakerRequestDTO request) {
        access.findWritableOwnedEvent(organizerId, eventId);
        Speaker speaker = findSpeaker(eventId, speakerId);
        applySpeakerRequest(speaker, request);
        return EventMapper.toSpeaker(speaker);
    }

    @Transactional
    public void deleteSpeaker(UUID organizerId, UUID eventId, UUID speakerId) {
        access.findWritableOwnedEvent(organizerId, eventId);
        Speaker speaker = findSpeaker(eventId, speakerId);
        sessionSpeakerRepository.deleteBySpeakerId(speaker.getId());
        speakerRepository.delete(speaker);
    }

    @Transactional(readOnly = true)
    public List<SessionResponseDTO> listOrganizerSessions(UUID organizerId, UUID eventId) {
        access.findOwnedEvent(organizerId, eventId);
        return toSessionResponses(sessionRepository.findByEventIdOrderByStartsAtAsc(eventId));
    }

    @Transactional(readOnly = true)
    public List<SessionResponseDTO> listPublicSessions(UUID eventId) {
        access.requirePublishedEvent(eventId);
        return toSessionResponses(sessionRepository.findByEventIdAndStatusOrderByStartsAtAsc(eventId, SessionStatus.PUBLISHED));
    }

    @Transactional
    public SessionResponseDTO createSession(UUID organizerId, UUID eventId, SessionRequestDTO request) {
        Event event = access.findWritableOwnedEvent(organizerId, eventId);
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
        Event event = access.findWritableOwnedEvent(organizerId, eventId);
        validateSessionRequest(event, request);
        EventSession session = findSession(eventId, sessionId);
        applySessionRequest(session, request);
        replaceSessionSpeakers(eventId, sessionId, request.speakerIds());
        return toSessionResponse(session);
    }

    @Transactional
    public void deleteSession(UUID organizerId, UUID eventId, UUID sessionId) {
        access.findWritableOwnedEvent(organizerId, eventId);
        EventSession session = findSession(eventId, sessionId);
        sessionSpeakerRepository.deleteBySessionId(session.getId());
        sessionRepository.delete(session);
    }

    private Speaker findSpeaker(UUID eventId, UUID speakerId) {
        return speakerRepository.findByIdAndEventId(speakerId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Speaker not found"));
    }

    private EventSession findSession(UUID eventId, UUID sessionId) {
        return sessionRepository.findByIdAndEventId(sessionId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Session not found"));
    }

    private void applySpeakerRequest(Speaker speaker, SpeakerRequestDTO request) {
        speaker.setName(request.name());
        speaker.setTitle(request.title());
        speaker.setOrganization(request.organization());
        speaker.setBio(request.bio());
        speaker.setPhotoUrl(StringUtils.hasText(request.photoUrl()) ? request.photoUrl() : null);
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
        Set<UUID> distinctIds = new LinkedHashSet<>(speakerIds);
        List<Speaker> speakers = speakerRepository.findAllById(distinctIds);
        Set<UUID> found = speakers.stream()
                .filter(speaker -> speaker.getEventId().equals(eventId))
                .map(Speaker::getId)
                .collect(Collectors.toSet());
        if (!found.containsAll(distinctIds)) {
            throw new ResponseStatusException(BAD_REQUEST, "Every session speaker must belong to the event");
        }
        for (UUID speakerId : distinctIds) {
            SessionSpeaker link = new SessionSpeaker();
            link.setSessionId(sessionId);
            link.setSpeakerId(speakerId);
            sessionSpeakerRepository.save(link);
        }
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
                        Collectors.mapping(link -> EventMapper.toSpeaker(speakers.get(link.getSpeakerId())), Collectors.toList())));
        return sessions.stream()
                .map(session -> EventMapper.toSession(session, speakersBySession.getOrDefault(session.getId(), List.of())))
                .toList();
    }
}
