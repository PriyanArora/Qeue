package io.github.priyanarora.qeue.eventservice.agenda;

import io.github.priyanarora.qeue.eventservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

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
    public ResponseEntity<SpeakerResponseDTO> createSpeaker(CurrentUser user,
                                                            @PathVariable UUID eventId,
                                                            @Valid @RequestBody SpeakerRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(agenda.createSpeaker(user.requireOrganizerId(), eventId, request));
    }

    @PutMapping("/organizer/events/{eventId}/speakers/{speakerId}")
    public SpeakerResponseDTO updateSpeaker(CurrentUser user,
                                            @PathVariable UUID eventId,
                                            @PathVariable UUID speakerId,
                                            @Valid @RequestBody SpeakerRequestDTO request) {
        return agenda.updateSpeaker(user.requireOrganizerId(), eventId, speakerId, request);
    }

    @DeleteMapping("/organizer/events/{eventId}/speakers/{speakerId}")
    public ResponseEntity<Void> deleteSpeaker(CurrentUser user,
                                              @PathVariable UUID eventId,
                                              @PathVariable UUID speakerId) {
        agenda.deleteSpeaker(user.requireOrganizerId(), eventId, speakerId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/organizer/events/{eventId}/sessions")
    public List<SessionResponseDTO> listOrganizerSessions(CurrentUser user,
                                                          @PathVariable UUID eventId) {
        return agenda.listOrganizerSessions(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/sessions")
    public ResponseEntity<SessionResponseDTO> createSession(CurrentUser user,
                                                            @PathVariable UUID eventId,
                                                            @Valid @RequestBody SessionRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(agenda.createSession(user.requireOrganizerId(), eventId, request));
    }

    @PutMapping("/organizer/events/{eventId}/sessions/{sessionId}")
    public SessionResponseDTO updateSession(CurrentUser user,
                                            @PathVariable UUID eventId,
                                            @PathVariable UUID sessionId,
                                            @Valid @RequestBody SessionRequestDTO request) {
        return agenda.updateSession(user.requireOrganizerId(), eventId, sessionId, request);
    }

    @DeleteMapping("/organizer/events/{eventId}/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(CurrentUser user,
                                              @PathVariable UUID eventId,
                                              @PathVariable UUID sessionId) {
        agenda.deleteSession(user.requireOrganizerId(), eventId, sessionId);
        return ResponseEntity.noContent().build();
    }
}
