package com.pm.registrationservice.controller;

import com.pm.registrationservice.dto.*;
import com.pm.registrationservice.model.RegistrationStatus;
import com.pm.registrationservice.service.RegistrationService;
import com.pm.registrationservice.service.RegistrationSort;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class RegistrationController {
    private final RegistrationService registrationService;

    public RegistrationController(RegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @GetMapping("/me/registrations")
    public List<RegistrationResponseDTO> listMyRegistrations(CurrentUser user) {
        return registrationService.listMyRegistrations(user.requireAttendeeId());
    }

    @PostMapping("/events/{eventId}/registrations")
    public ResponseEntity<RegistrationResponseDTO> register(@PathVariable UUID eventId,
                                                            CurrentUser user,
                                                            @Valid @RequestBody RegistrationRequestDTO request) {
        RegistrationResponseDTO response = registrationService.register(eventId, user.requireAttendeeId(), user.email(), user.name(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/registrations/{registrationId}")
    public RegistrationResponseDTO cancel(@PathVariable UUID registrationId, CurrentUser user) {
        return registrationService.cancel(registrationId, user.requireAttendeeId());
    }

    @GetMapping("/me/registrations/{registrationId}/ticket")
    public ResponseEntity<TicketResponseDTO> getTicket(@PathVariable UUID registrationId, CurrentUser user) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(registrationService.getTicket(registrationId, user.requireAttendeeId()));
    }

    @GetMapping("/organizer/events/{eventId}/registrations")
    public List<RegistrationResponseDTO> listOrganizerRegistrations(@PathVariable UUID eventId,
                                                                    CurrentUser user,
                                                                    @RequestParam(required = false) RegistrationStatus status,
                                                                    @RequestParam(required = false) UUID registrationTypeId,
                                                                    @RequestParam(required = false) String query,
                                                                    @RequestParam(defaultValue = "createdAtDesc") RegistrationSort sort) {
        return registrationService.listOrganizerRegistrations(user.requireOrganizerId(), eventId, status, registrationTypeId, query, sort);
    }

    @GetMapping("/organizer/events/{eventId}/registrations/export.csv")
    public ResponseEntity<String> exportOrganizerRegistrations(@PathVariable UUID eventId, CurrentUser user) {
        String csv = registrationService.exportOrganizerRegistrations(user.requireOrganizerId(), eventId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"qeue-event-" + eventId + "-registrations.csv\"")
                .contentType(new MediaType("text", "csv"))
                .body(csv);
    }

    @GetMapping("/organizer/events/{eventId}/registrations/{registrationId}")
    public RegistrationResponseDTO getOrganizerRegistration(@PathVariable UUID eventId,
                                                            @PathVariable UUID registrationId,
                                                            CurrentUser user) {
        return registrationService.getOrganizerRegistration(user.requireOrganizerId(), eventId, registrationId);
    }

    @PostMapping("/organizer/events/{eventId}/check-in")
    public CheckInResponseDTO checkIn(@PathVariable UUID eventId,
                                      CurrentUser user,
                                      @Valid @RequestBody CheckInRequestDTO request) {
        return registrationService.checkIn(user.requireOrganizerId(), eventId, request);
    }

    @GetMapping("/organizer/events/{eventId}/analytics")
    public EventAnalyticsResponseDTO analytics(@PathVariable UUID eventId, CurrentUser user) {
        return registrationService.analytics(user.requireOrganizerId(), eventId);
    }

    @PostMapping("/events/{eventId}/surveys/{surveyId}/responses")
    public ResponseEntity<SurveySubmissionResponseDTO> submitSurvey(@PathVariable UUID eventId,
                                                                    @PathVariable UUID surveyId,
                                                                    CurrentUser user,
                                                                    @Valid @RequestBody SurveySubmissionRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(registrationService.submitSurvey(eventId, surveyId, user.requireAttendeeId(), request));
    }

    @GetMapping("/organizer/events/{eventId}/surveys/{surveyId}/responses")
    public List<SurveySubmissionResponseDTO> listSurveyResponses(@PathVariable UUID eventId,
                                                                 @PathVariable UUID surveyId,
                                                                 CurrentUser user) {
        return registrationService.listSurveyResponses(user.requireOrganizerId(), eventId, surveyId);
    }
}
