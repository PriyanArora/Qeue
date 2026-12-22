package io.github.priyanarora.qeue.eventservice.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Loads or locks an event and checks the caller owns it, and every feature service goes through here. */
@Component
public class EventAccess {
    private static final Logger log = LoggerFactory.getLogger(EventAccess.class);

    private final EventRepository eventRepository;

    EventAccess(EventRepository eventRepository) {
        this.eventRepository = eventRepository;
    }

    public Event findOwnedEvent(UUID organizerId, UUID eventId) {
        return requireOwner(organizerId, eventRepository.findById(eventId)
                .orElseThrow(() -> eventNotFound(eventId)));
    }

    public Event lockOwnedEvent(UUID organizerId, UUID eventId) {
        return requireOwner(organizerId, eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> eventNotFound(eventId)));
    }

    public Event requirePublishedEvent(UUID eventId) {
        // A draft looks missing, so its id reveals nothing
        return eventRepository.findById(eventId)
                .filter(Event::isPublished)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND,
                        "Published event not found with id " + eventId));
    }

    private static Event requireOwner(UUID organizerId, Event event) {
        // Another organizer's event looks missing, so its id reveals nothing
        if (!event.getOrganizerId().equals(organizerId)) {
            log.warn("Event of another organizer action=ownership_denied userId={} eventId={}", organizerId,
                    event.getId());
            throw eventNotFound(event.getId());
        }

        return event;
    }

    private static ResponseStatusException eventNotFound(UUID eventId) {
        return new ResponseStatusException(NOT_FOUND, "Event not found with id " + eventId);
    }
}
