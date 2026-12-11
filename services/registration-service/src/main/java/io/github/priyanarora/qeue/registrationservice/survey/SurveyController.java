package io.github.priyanarora.qeue.registrationservice.survey;

import io.github.priyanarora.qeue.registrationservice.web.CurrentUser;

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
    private final SurveySubmissionService surveyService;

    SurveyController(SurveySubmissionService surveyService) {
        this.surveyService = surveyService;
    }

    @PostMapping("/events/{eventId}/surveys/{surveyId}/responses")
    @ResponseStatus(CREATED)
    public SurveySubmissionResponseDTO submitSurvey(
            @PathVariable UUID eventId,
            @PathVariable UUID surveyId,
            CurrentUser user,
            @Valid @RequestBody SurveySubmissionRequestDTO request) {
        return surveyService.submitSurvey(eventId, surveyId, user.requireAttendeeId(), request);
    }

    @GetMapping("/organizer/events/{eventId}/surveys/{surveyId}/responses")
    public List<SurveySubmissionResponseDTO> listSurveyResponses(@PathVariable UUID eventId,
                                                                 @PathVariable UUID surveyId,
                                                                 CurrentUser user) {
        return surveyService.listSurveyResponses(user.requireOrganizerId(), eventId, surveyId);
    }
}
