package io.github.priyanarora.qeue.eventservice.event;

import io.github.priyanarora.qeue.eventservice.outbox.EventOutbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

/** Event drafts, publish and cancel, plus the public and organizer event reads. */
@Service
public class EventLifecycleService {
    private static final Logger log = LoggerFactory.getLogger(EventLifecycleService.class);
    // Soonest first for attendees, latest first for organizers, the id breaks ties so pages never overlap
    private static final Sort PUBLIC_ORDER = Sort.by("startsAt", "id");
    private static final Sort ORGANIZER_ORDER = Sort.by(Sort.Direction.DESC, "startsAt", "id");
    private final EventRepository eventRepository;
    private final EventAccess access;
    private final EventOutbox outbox;

    EventLifecycleService(EventRepository eventRepository,
                          EventAccess access,
                          EventOutbox outbox) {
        this.eventRepository = eventRepository;
        this.access = access;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public Page<EventSummaryResponseDTO> listPublishedEvents(Pageable page) {
        return eventRepository.findByStatusAndEndsAtAfter(EventStatus.PUBLISHED, Instant.now(),
                        fixedOrder(page, PUBLIC_ORDER))
                .map(EventMapper::toSummary);
    }

    @Transactional(readOnly = true)
    public EventDetailResponseDTO getPublishedEvent(UUID eventId) {
        return EventMapper.toDetail(access.requirePublishedEvent(eventId));
    }

    @Transactional(readOnly = true)
    public Page<EventSummaryResponseDTO> listOrganizerEvents(UUID organizerId, Pageable page) {
        return eventRepository.findByOrganizerId(organizerId, fixedOrder(page, ORGANIZER_ORDER))
                .map(EventMapper::toSummary);
    }

    @Transactional(readOnly = true)
    public EventDetailResponseDTO getOrganizerEvent(UUID organizerId, UUID eventId) {
        return EventMapper.toDetail(access.findOwnedEvent(organizerId, eventId));
    }

    @Transactional
    public EventDetailResponseDTO createDraft(UUID organizerId, EventRequestDTO request) {
        Event event = new Event();
        event.setOrganizerId(organizerId);
        applyEventRequest(event, request);
        return flushedDetail(eventRepository.save(event));
    }

    @Transactional
    public EventDetailResponseDTO updateDraft(UUID organizerId, UUID eventId, EventRequestDTO request) {
        Event event = access.lockOwnedEvent(organizerId, eventId);
        event.requireDraft();
        requireSessionsInside(eventId, request);
        applyEventRequest(event, request);
        return flushedDetail(event);
    }

    @Transactional
    public EventDetailResponseDTO publish(UUID organizerId, UUID eventId) {
        Event event = access.lockOwnedEvent(organizerId, eventId);
        event.publish(Instant.now());
        outbox.eventPublished(event);
        EventDetailResponseDTO detail = flushedDetail(event);
        log.info("Event published action=event_published userId={} eventId={}", organizerId, eventId);
        return detail;
    }

    @Transactional
    public EventDetailResponseDTO cancel(UUID organizerId, UUID eventId) {
        Event event = access.lockOwnedEvent(organizerId, eventId);

        // A draft was never announced, so no other service has anything to cancel.
        if (event.cancel(Instant.now())) {
            outbox.eventCancelled(event);
        }

        EventDetailResponseDTO detail = flushedDetail(event);
        log.info("Event cancelled action=event_cancelled userId={} eventId={}", organizerId, eventId);
        return detail;
    }

    // Session writes hold the same event lock, so no session can move in after this check
    private void requireSessionsInside(UUID eventId, EventRequestDTO request) {
        Map<String, String> fields = new LinkedHashMap<>();

        if (eventRepository.hasSessionStartingBefore(eventId, request.startsAt())) {
            fields.put("startsAt", "A session starts before this time");
        }

        if (eventRepository.hasSessionEndingAfter(eventId, request.endsAt())) {
            fields.put("endsAt", "A session ends after this time");
        }

        if (!fields.isEmpty()) {
            ResponseStatusException invalid = new ResponseStatusException(BAD_REQUEST, "Validation failed");
            invalid.getBody().setProperty("fields", fields);
            throw invalid;
        }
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

    // Keeps the requested page and size but drops any client sort, and caps the page so its offset fits an int
    private static Pageable fixedOrder(Pageable page, Sort order) {
        int lastPage = Integer.MAX_VALUE / page.getPageSize();
        return PageRequest.of(Math.min(page.getPageNumber(), lastPage), page.getPageSize(), order);
    }
}
