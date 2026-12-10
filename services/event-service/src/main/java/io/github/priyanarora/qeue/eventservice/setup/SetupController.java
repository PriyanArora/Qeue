package io.github.priyanarora.qeue.eventservice.setup;

import io.github.priyanarora.qeue.eventservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
class SetupController {
    private final EventSetupService setup;

    SetupController(EventSetupService setup) {
        this.setup = setup;
    }

    @GetMapping("/events/{eventId}/registration-questions")
    public List<RegistrationQuestionResponseDTO> listPublicQuestions(@PathVariable UUID eventId) {
        return setup.listPublicQuestions(eventId);
    }

    @GetMapping("/events/{eventId}/registration-types")
    public List<RegistrationTypeResponseDTO> listPublicTypes(@PathVariable UUID eventId) {
        return setup.listPublicTypes(eventId);
    }

    @GetMapping("/organizer/events/{eventId}/registration-questions")
    public List<RegistrationQuestionResponseDTO> listOrganizerQuestions(CurrentUser user,
                                                                        @PathVariable UUID eventId) {
        return setup.listOrganizerQuestions(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/registration-questions")
    public ResponseEntity<RegistrationQuestionResponseDTO> createQuestion(CurrentUser user,
                                                                          @PathVariable UUID eventId,
                                                                          @Valid @RequestBody RegistrationQuestionRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(setup.createQuestion(user.requireOrganizerId(), eventId, request));
    }

    @PutMapping("/organizer/events/{eventId}/registration-questions/{questionId}")
    public RegistrationQuestionResponseDTO updateQuestion(CurrentUser user,
                                                          @PathVariable UUID eventId,
                                                          @PathVariable UUID questionId,
                                                          @Valid @RequestBody RegistrationQuestionRequestDTO request) {
        return setup.updateQuestion(user.requireOrganizerId(), eventId, questionId, request);
    }

    @GetMapping("/organizer/events/{eventId}/registration-types")
    public List<RegistrationTypeResponseDTO> listOrganizerTypes(CurrentUser user,
                                                                @PathVariable UUID eventId) {
        return setup.listOrganizerTypes(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/registration-types")
    public ResponseEntity<RegistrationTypeResponseDTO> createType(CurrentUser user,
                                                                  @PathVariable UUID eventId,
                                                                  @Valid @RequestBody RegistrationTypeRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(setup.createType(user.requireOrganizerId(), eventId, request));
    }

    @PutMapping("/organizer/events/{eventId}/registration-types/{typeId}")
    public RegistrationTypeResponseDTO updateType(CurrentUser user,
                                                  @PathVariable UUID eventId,
                                                  @PathVariable UUID typeId,
                                                  @Valid @RequestBody RegistrationTypeRequestDTO request) {
        return setup.updateType(user.requireOrganizerId(), eventId, typeId, request);
    }
}
