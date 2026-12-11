package io.github.priyanarora.qeue.eventservice.agenda;

import io.github.priyanarora.qeue.eventservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.NO_CONTENT;

@RestController
@RequestMapping("/api")
class AgendaController {
    private final EventAgendaService agenda;

    AgendaController(EventAgendaService agenda) {
        this.agenda = agenda;
    }

    @GetMapping("/events/{eventId}/speakers")
    public List<SpeakerResponseDTO> listPublicSpeakers(@PathVariable UUID eventId) {
        return agenda.listPublicSpeakers(eventId);
    }

    @GetMapping("/events/{eventId}/sessions")
    public List<SessionResponseDTO> listPublicSessions(@PathVariable UUID eventId) {
        return agenda.listPublicSessions(eventId);
    }

    @GetMapping("/organizer/events/{eventId}/speakers")
    public List<SpeakerResponseDTO> listOrganizerSpeakers(CurrentUser user,
                                                          @PathVariable UUID eventId) {
        return agenda.listOrganizerSpeakers(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/speakers")
    @ResponseStatus(CREATED)
    public SpeakerResponseDTO createSpeaker(
            CurrentUser user,
            @PathVariable UUID eventId,
            @Valid @RequestBody SpeakerRequestDTO request) {
        return agenda.createSpeaker(user.requireOrganizerId(), eventId, request);
    }

    @PutMapping("/organizer/events/{eventId}/speakers/{speakerId}")
    public SpeakerResponseDTO updateSpeaker(CurrentUser user,
                                            @PathVariable UUID eventId,
                                            @PathVariable UUID speakerId,
                                            @Valid @RequestBody SpeakerRequestDTO request) {
        return agenda.updateSpeaker(user.requireOrganizerId(), eventId, speakerId, request);
    }

    @DeleteMapping("/organizer/events/{eventId}/speakers/{speakerId}")
    @ResponseStatus(NO_CONTENT)
    public void deleteSpeaker(
            CurrentUser user,
            @PathVariable UUID eventId,
            @PathVariable UUID speakerId) {
        agenda.deleteSpeaker(user.requireOrganizerId(), eventId, speakerId);
    }

    @GetMapping("/organizer/events/{eventId}/sessions")
    public List<SessionResponseDTO> listOrganizerSessions(CurrentUser user,
                                                          @PathVariable UUID eventId) {
        return agenda.listOrganizerSessions(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/sessions")
    @ResponseStatus(CREATED)
    public SessionResponseDTO createSession(
            CurrentUser user,
            @PathVariable UUID eventId,
            @Valid @RequestBody SessionRequestDTO request) {
        return agenda.createSession(user.requireOrganizerId(), eventId, request);
    }

    @PutMapping("/organizer/events/{eventId}/sessions/{sessionId}")
    public SessionResponseDTO updateSession(CurrentUser user,
                                            @PathVariable UUID eventId,
                                            @PathVariable UUID sessionId,
                                            @Valid @RequestBody SessionRequestDTO request) {
        return agenda.updateSession(user.requireOrganizerId(), eventId, sessionId, request);
    }

    @DeleteMapping("/organizer/events/{eventId}/sessions/{sessionId}")
    @ResponseStatus(NO_CONTENT)
    public void deleteSession(
            CurrentUser user,
            @PathVariable UUID eventId,
            @PathVariable UUID sessionId) {
        agenda.deleteSession(user.requireOrganizerId(), eventId, sessionId);
    }
}
