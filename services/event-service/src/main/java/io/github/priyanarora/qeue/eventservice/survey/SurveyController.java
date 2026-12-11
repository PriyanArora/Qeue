package io.github.priyanarora.qeue.eventservice.survey;

import io.github.priyanarora.qeue.eventservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.CREATED;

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
    @ResponseStatus(CREATED)
    public SurveyResponseDTO createSurvey(
            CurrentUser user,
            @PathVariable UUID eventId,
            @Valid @RequestBody SurveyRequestDTO request) {
        return surveys.createSurvey(user.requireOrganizerId(), eventId, request);
    }
}
