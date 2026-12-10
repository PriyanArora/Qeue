package com.pm.eventservice.service;

import com.pm.eventservice.model.Event;
import com.pm.eventservice.model.EventStatus;
import com.pm.eventservice.repository.EventRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Loads an event and checks the caller may use it; every feature service goes through here. */
@Component
class EventAccess {
    private final EventRepository eventRepository;

    EventAccess(EventRepository eventRepository) {
        this.eventRepository = eventRepository;
    }

    Event findOwnedEvent(UUID organizerId, UUID eventId) {
        return requireOwner(organizerId, eventRepository.findById(eventId)
                .orElseThrow(() -> eventNotFound(eventId)));
    }

    Event lockOwnedEvent(UUID organizerId, UUID eventId) {
        return requireOwner(organizerId, eventRepository.findByIdForUpdate(eventId)
                .orElseThrow(() -> eventNotFound(eventId)));
    }

    Event findEditableOwnedEvent(UUID organizerId, UUID eventId) {
        Event event = lockOwnedEvent(organizerId, eventId);
        if (event.getStatus() != EventStatus.DRAFT) {
            throw new ResponseStatusException(CONFLICT, "This event setup can only be changed while the event is a draft");
        }
        return event;
    }

    // Locked so a concurrent cancel cannot slip in between this check and the write.
    Event findWritableOwnedEvent(UUID organizerId, UUID eventId) {
        Event event = lockOwnedEvent(organizerId, eventId);
        if (event.getStatus() == EventStatus.CANCELLED) {
            throw new ResponseStatusException(CONFLICT, "Cancelled events cannot be changed");
        }
        return event;
    }

    Event requirePublishedEvent(UUID eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> eventNotFound(eventId));
        if (event.getStatus() != EventStatus.PUBLISHED) {
            throw new ResponseStatusException(NOT_FOUND, "Published event not found with id " + eventId);
        }
        return event;
    }

    private static Event requireOwner(UUID organizerId, Event event) {
        if (!event.getOrganizerId().equals(organizerId)) {
            throw new ResponseStatusException(FORBIDDEN, "Organizer does not own this event");
        }
        return event;
    }

    private static ResponseStatusException eventNotFound(UUID eventId) {
        return new ResponseStatusException(NOT_FOUND, "Event not found with id " + eventId);
    }
}
