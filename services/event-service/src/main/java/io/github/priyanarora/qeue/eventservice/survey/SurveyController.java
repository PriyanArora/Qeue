package io.github.priyanarora.qeue.eventservice.survey;

import io.github.priyanarora.qeue.eventservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
class SurveyController {
    private final SurveyService surveys;

    SurveyController(SurveyService surveys) {
        this.surveys = surveys;
    }

    @GetMapping("/events/{eventId}/surveys/active")
    public SurveyResponseDTO getActiveSurvey(@PathVariable UUID eventId) {
        return surveys.getActiveSurvey(eventId);
    }

    @GetMapping("/organizer/events/{eventId}/surveys")
    public List<SurveyResponseDTO> listOrganizerSurveys(CurrentUser user,
                                                        @PathVariable UUID eventId) {
        return surveys.listOrganizerSurveys(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/organizer/events/{eventId}/surveys")
    public ResponseEntity<SurveyResponseDTO> createSurvey(CurrentUser user,
                                                          @PathVariable UUID eventId,
                                                          @Valid @RequestBody SurveyRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(surveys.createSurvey(user.requireOrganizerId(), eventId, request));
    }
}
