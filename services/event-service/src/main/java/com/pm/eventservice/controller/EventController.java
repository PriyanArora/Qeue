package com.pm.eventservice.controller;

import com.pm.eventservice.config.CurrentUser;
import com.pm.eventservice.dto.*;
import com.pm.eventservice.service.EventService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class EventController {
    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @GetMapping("/events")
    public List<EventSummaryResponseDTO> listPublishedEvents() {
        return eventService.listPublishedEvents();
    }

    @GetMapping("/events/{eventId}")
    public EventDetailResponseDTO getPublishedEvent(@PathVariable UUID eventId) {
        return eventService.getPublishedEvent(eventId);
    }

    @GetMapping("/events/{eventId}/registration-questions")
    public List<RegistrationQuestionResponseDTO> listPublicQuestions(@PathVariable UUID eventId) {
        return eventService.listPublicQuestions(eventId);
    }

    @GetMapping("/events/{eventId}/registration-types")
    public List<RegistrationTypeResponseDTO> listPublicTypes(@PathVariable UUID eventId) {
        return eventService.listPublicTypes(eventId);
    }

    @GetMapping("/events/{eventId}/speakers")
    public List<SpeakerResponseDTO> listPublicSpeakers(@PathVariable UUID eventId) {
        return eventService.listPublicSpeakers(eventId);
    }

    @GetMapping("/events/{eventId}/sessions")
    public List<SessionResponseDTO> listPublicSessions(@PathVariable UUID eventId) {
        return eventService.listPublicSessions(eventId);
    }

    @GetMapping("/events/{eventId}/surveys/active")
    public SurveyResponseDTO getActiveSurvey(@PathVariable UUID eventId) {
        return eventService.getActiveSurvey(eventId);
    }

    @GetMapping("/organizer/events")
    public List<EventSummaryResponseDTO> listOrganizerEvents(CurrentUser user) {
        return eventService.listOrganizerEvents(user.organizerId());
    }

    @GetMapping("/organizer/events/{eventId}")
    public EventDetailResponseDTO getOrganizerEvent(CurrentUser user,
                                                    @PathVariable UUID eventId) {
        return eventService.getOrganizerEvent(user.organizerId(), eventId);
    }

    @PostMapping("/organizer/events")
    public ResponseEntity<EventDetailResponseDTO> createDraft(CurrentUser user,
                                                              @Valid @RequestBody EventRequestDTO request) {
        EventDetailResponseDTO response = eventService.createDraft(user.organizerId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/organizer/events/{eventId}")
    public EventDetailResponseDTO updateDraft(CurrentUser user,
                                              @PathVariable UUID eventId,
                                              @Valid @RequestBody EventRequestDTO request) {
        return eventService.updateDraft(user.organizerId(), eventId, request);
    }

    @PostMapping("/organizer/events/{eventId}/publish")
    public EventDetailResponseDTO publish(CurrentUser user,
                                          @PathVariable UUID eventId) {
        return eventService.publish(user.organizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/cancel")
    public EventDetailResponseDTO cancel(CurrentUser user,
                                         @PathVariable UUID eventId) {
        return eventService.cancel(user.organizerId(), eventId);
    }

    @GetMapping("/organizer/events/{eventId}/registration-questions")
    public List<RegistrationQuestionResponseDTO> listOrganizerQuestions(CurrentUser user,
                                                                        @PathVariable UUID eventId) {
        return eventService.listOrganizerQuestions(user.organizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/registration-questions")
    public ResponseEntity<RegistrationQuestionResponseDTO> createQuestion(CurrentUser user,
                                                                          @PathVariable UUID eventId,
                                                                          @Valid @RequestBody RegistrationQuestionRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.createQuestion(user.organizerId(), eventId, request));
    }

    @PutMapping("/organizer/events/{eventId}/registration-questions/{questionId}")
    public RegistrationQuestionResponseDTO updateQuestion(CurrentUser user,
                                                          @PathVariable UUID eventId,
                                                          @PathVariable UUID questionId,
                                                          @Valid @RequestBody RegistrationQuestionRequestDTO request) {
        return eventService.updateQuestion(user.organizerId(), eventId, questionId, request);
    }

    @DeleteMapping("/organizer/events/{eventId}/registration-questions/{questionId}")
    public ResponseEntity<Void> deactivateQuestion(CurrentUser user,
                                                   @PathVariable UUID eventId,
                                                   @PathVariable UUID questionId) {
        eventService.deactivateQuestion(user.organizerId(), eventId, questionId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/organizer/events/{eventId}/registration-types")
    public List<RegistrationTypeResponseDTO> listOrganizerTypes(CurrentUser user,
                                                                @PathVariable UUID eventId) {
        return eventService.listOrganizerTypes(user.organizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/registration-types")
    public ResponseEntity<RegistrationTypeResponseDTO> createType(CurrentUser user,
                                                                  @PathVariable UUID eventId,
                                                                  @Valid @RequestBody RegistrationTypeRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.createType(user.organizerId(), eventId, request));
    }

    @PutMapping("/organizer/events/{eventId}/registration-types/{typeId}")
    public RegistrationTypeResponseDTO updateType(CurrentUser user,
                                                  @PathVariable UUID eventId,
                                                  @PathVariable UUID typeId,
                                                  @Valid @RequestBody RegistrationTypeRequestDTO request) {
        return eventService.updateType(user.organizerId(), eventId, typeId, request);
    }

    @DeleteMapping("/organizer/events/{eventId}/registration-types/{typeId}")
    public ResponseEntity<Void> deactivateType(CurrentUser user,
                                               @PathVariable UUID eventId,
                                               @PathVariable UUID typeId) {
        eventService.deactivateType(user.organizerId(), eventId, typeId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/organizer/events/{eventId}/speakers")
    public List<SpeakerResponseDTO> listOrganizerSpeakers(CurrentUser user,
                                                          @PathVariable UUID eventId) {
        return eventService.listOrganizerSpeakers(user.organizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/speakers")
    public ResponseEntity<SpeakerResponseDTO> createSpeaker(CurrentUser user,
                                                            @PathVariable UUID eventId,
                                                            @Valid @RequestBody SpeakerRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.createSpeaker(user.organizerId(), eventId, request));
    }

    @PutMapping("/organizer/events/{eventId}/speakers/{speakerId}")
    public SpeakerResponseDTO updateSpeaker(CurrentUser user,
                                            @PathVariable UUID eventId,
                                            @PathVariable UUID speakerId,
                                            @Valid @RequestBody SpeakerRequestDTO request) {
        return eventService.updateSpeaker(user.organizerId(), eventId, speakerId, request);
    }

    @DeleteMapping("/organizer/events/{eventId}/speakers/{speakerId}")
    public ResponseEntity<Void> deleteSpeaker(CurrentUser user,
                                              @PathVariable UUID eventId,
                                              @PathVariable UUID speakerId) {
        eventService.deleteSpeaker(user.organizerId(), eventId, speakerId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/organizer/events/{eventId}/sessions")
    public List<SessionResponseDTO> listOrganizerSessions(CurrentUser user,
                                                          @PathVariable UUID eventId) {
        return eventService.listOrganizerSessions(user.organizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/sessions")
    public ResponseEntity<SessionResponseDTO> createSession(CurrentUser user,
                                                            @PathVariable UUID eventId,
                                                            @Valid @RequestBody SessionRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.createSession(user.organizerId(), eventId, request));
    }

    @PutMapping("/organizer/events/{eventId}/sessions/{sessionId}")
    public SessionResponseDTO updateSession(CurrentUser user,
                                            @PathVariable UUID eventId,
                                            @PathVariable UUID sessionId,
                                            @Valid @RequestBody SessionRequestDTO request) {
        return eventService.updateSession(user.organizerId(), eventId, sessionId, request);
    }

    @DeleteMapping("/organizer/events/{eventId}/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(CurrentUser user,
                                              @PathVariable UUID eventId,
                                              @PathVariable UUID sessionId) {
        eventService.deleteSession(user.organizerId(), eventId, sessionId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/organizer/events/{eventId}/surveys")
    public List<SurveyResponseDTO> listOrganizerSurveys(CurrentUser user,
                                                        @PathVariable UUID eventId) {
        return eventService.listOrganizerSurveys(user.organizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/surveys")
    public ResponseEntity<SurveyResponseDTO> createSurvey(CurrentUser user,
                                                          @PathVariable UUID eventId,
                                                          @Valid @RequestBody SurveyRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.createSurvey(user.organizerId(), eventId, request));
    }
}
