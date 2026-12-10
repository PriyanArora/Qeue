package io.github.priyanarora.qeue.registrationservice.survey;

import io.github.priyanarora.qeue.registrationservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
class SurveyController {
    private final SurveySubmissionService surveyService;

    SurveyController(SurveySubmissionService surveyService) {
        this.surveyService = surveyService;
    }

    @PostMapping("/events/{eventId}/surveys/{surveyId}/responses")
    public ResponseEntity<SurveySubmissionResponseDTO> submitSurvey(@PathVariable UUID eventId,
                                                                    @PathVariable UUID surveyId,
                                                                    CurrentUser user,
                                                                    @Valid @RequestBody SurveySubmissionRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(surveyService.submitSurvey(eventId, surveyId, user.requireAttendeeId(), request));
    }

    @GetMapping("/organizer/events/{eventId}/surveys/{surveyId}/responses")
    public List<SurveySubmissionResponseDTO> listSurveyResponses(@PathVariable UUID eventId,
                                                                 @PathVariable UUID surveyId,
                                                                 CurrentUser user) {
        return surveyService.listSurveyResponses(user.requireOrganizerId(), eventId, surveyId);
    }
}
