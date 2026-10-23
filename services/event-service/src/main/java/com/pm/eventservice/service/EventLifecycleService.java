package com.pm.eventservice.service;

import com.pm.eventservice.dto.EventDetailResponseDTO;
import com.pm.eventservice.dto.EventRequestDTO;
import com.pm.eventservice.dto.EventSummaryResponseDTO;
import com.pm.eventservice.mapper.EventMapper;
import com.pm.eventservice.model.Event;
import com.pm.eventservice.model.EventStatus;
import com.pm.eventservice.model.SurveyStatus;
import com.pm.eventservice.repository.EventRepository;
import com.pm.eventservice.repository.SurveyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static com.pm.eventservice.config.EventRabbitConfig.EVENT_CANCELLED_ROUTING_KEY;
import static com.pm.eventservice.config.EventRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;

/** Event drafts, publish and cancel, plus the public and organizer event reads. */
@Service
public class EventLifecycleService {
    private final EventRepository eventRepository;
    private final SurveyRepository surveyRepository;
    private final EventAccess access;
    private final EventOutbox outbox;

    EventLifecycleService(EventRepository eventRepository,
                          SurveyRepository surveyRepository,
                          EventAccess access,
                          EventOutbox outbox) {
        this.eventRepository = eventRepository;
        this.surveyRepository = surveyRepository;
        this.access = access;
        this.outbox = outbox;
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
        return EventMapper.toDetail(access.requirePublishedEvent(eventId));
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
        return EventMapper.toDetail(access.findOwnedEvent(organizerId, eventId));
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
        Event event = access.lockOwnedEvent(organizerId, eventId);
        if (event.getStatus() != EventStatus.DRAFT) {
            throw new ResponseStatusException(CONFLICT, "Only draft events can be updated");
        }
        applyEventRequest(event, request);
        return flushedDetail(event);
    }

    @Transactional
    public EventDetailResponseDTO publish(UUID organizerId, UUID eventId) {
        Event event = access.lockOwnedEvent(organizerId, eventId);
        if (event.getStatus() != EventStatus.DRAFT) {
            throw new ResponseStatusException(CONFLICT, "Only draft events can be published");
        }
        if (!event.getStartsAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(CONFLICT, "Events that have already started cannot be published");
        }
        event.setStatus(EventStatus.PUBLISHED);
        outbox.eventMessage(event, "EventPublished", EVENT_PUBLISHED_ROUTING_KEY);
        // Written after EventPublished so registration-service never sees a survey for an unknown event (CAP-18).
        surveyRepository.findFirstByEventIdAndStatusOrderByCreatedAtDesc(eventId, SurveyStatus.ACTIVE)
                .ifPresent(outbox::surveyPublished);
        return flushedDetail(event);
    }

    @Transactional
    public EventDetailResponseDTO cancel(UUID organizerId, UUID eventId) {
        Event event = access.lockOwnedEvent(organizerId, eventId);
        EventStatus previousStatus = event.getStatus();
        if (previousStatus == EventStatus.CANCELLED) {
            return EventMapper.toDetail(event);
        }
        event.setStatus(EventStatus.CANCELLED);
        // A draft was never announced, so no other service has anything to cancel.
        if (previousStatus == EventStatus.PUBLISHED) {
            outbox.eventMessage(event, "EventCancelled", EVENT_CANCELLED_ROUTING_KEY);
        }
        return flushedDetail(event);
    }

    // Flush so Hibernate fills createdAt/updatedAt before the response reads them.
    private EventDetailResponseDTO flushedDetail(Event event) {
        eventRepository.flush();
        return EventMapper.toDetail(event);
    }

    private void applyEventRequest(Event event, EventRequestDTO request) {
        event.setTitle(request.title());
        event.setDescription(request.description());
        event.setEventFormat(request.eventFormat());
        event.setCategory(request.category());
        event.setBannerImageUrl(StringUtils.hasText(request.bannerImageUrl()) ? request.bannerImageUrl() : null);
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
}
