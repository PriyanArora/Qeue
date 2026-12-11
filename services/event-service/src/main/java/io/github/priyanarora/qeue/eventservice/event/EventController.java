package io.github.priyanarora.qeue.eventservice.event;

import io.github.priyanarora.qeue.eventservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static org.springframework.http.HttpStatus.CREATED;

@RestController
@RequestMapping("/api")
class EventController {
    private final EventLifecycleService events;

    EventController(EventLifecycleService events) {
        this.events = events;
    }

    @GetMapping("/events")
    public PagedModel<EventSummaryResponseDTO> listPublishedEvents(Pageable page) {
        return new PagedModel<>(events.listPublishedEvents(page));
    }

    @GetMapping("/events/{eventId}")
    public EventDetailResponseDTO getPublishedEvent(@PathVariable UUID eventId) {
        return events.getPublishedEvent(eventId);
    }

    @GetMapping("/organizer/events")
    public PagedModel<EventSummaryResponseDTO> listOrganizerEvents(CurrentUser user, Pageable page) {
        return new PagedModel<>(events.listOrganizerEvents(user.requireOrganizerId(), page));
    }

    @GetMapping("/organizer/events/{eventId}")
    public EventDetailResponseDTO getOrganizerEvent(CurrentUser user,
                                                    @PathVariable UUID eventId) {
        return events.getOrganizerEvent(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/organizer/events")
    @ResponseStatus(CREATED)
    public EventDetailResponseDTO createDraft(
            CurrentUser user,
            @Valid @RequestBody EventRequestDTO request) {
        return events.createDraft(user.requireOrganizerId(), request);
    }

    @PutMapping("/organizer/events/{eventId}")
    public EventDetailResponseDTO updateDraft(CurrentUser user,
                                              @PathVariable UUID eventId,
                                              @Valid @RequestBody EventRequestDTO request) {
        return events.updateDraft(user.requireOrganizerId(), eventId, request);
    }

    @PostMapping("/organizer/events/{eventId}/publish")
    public EventDetailResponseDTO publish(CurrentUser user,
                                          @PathVariable UUID eventId) {
        return events.publish(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/cancel")
    public EventDetailResponseDTO cancel(CurrentUser user,
                                         @PathVariable UUID eventId) {
        return events.cancel(user.requireOrganizerId(), eventId);
    }
}
