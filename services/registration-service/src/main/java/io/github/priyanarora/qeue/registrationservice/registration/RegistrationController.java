package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static org.springframework.http.HttpStatus.CREATED;

@RestController
@RequestMapping("/api")
class RegistrationController {
    private static final MediaType TEXT_CSV = new MediaType("text", "csv");

    private final RegistrationService registrationService;
    private final OrganizerRegistrationService organizerService;

    RegistrationController(RegistrationService registrationService,
                           OrganizerRegistrationService organizerService) {
        this.registrationService = registrationService;
        this.organizerService = organizerService;
    }

    @GetMapping("/me/registrations")
    public PagedModel<RegistrationResponseDTO> listMyRegistrations(CurrentUser user, Pageable page) {
        return new PagedModel<>(registrationService.listMyRegistrations(user.requireAttendeeId(), page));
    }

    @GetMapping("/me/events/{eventId}/registration")
    public CallerRegistrationDTO callerRegistration(@PathVariable UUID eventId, CurrentUser user) {
        return registrationService.callerRegistration(eventId, user.requireAttendeeId());
    }

    @PostMapping("/events/{eventId}/registrations")
    @ResponseStatus(CREATED)
    public RegistrationResponseDTO register(
            @PathVariable UUID eventId,
            CurrentUser user,
            @Valid @RequestBody RegistrationRequestDTO request) {
        Attendee attendee = new Attendee(user.requireAttendeeId(), user.email(), user.name());
        return registrationService.register(eventId, attendee, request);
    }

    @PostMapping("/registrations/{registrationId}/cancel")
    public RegistrationResponseDTO cancel(@PathVariable UUID registrationId, CurrentUser user) {
        return registrationService.cancel(registrationId, user.requireAttendeeId());
    }

    @GetMapping("/organizer/events/{eventId}/registrations")
    public PagedModel<RegistrationResponseDTO> listOrganizerRegistrations(
            @PathVariable UUID eventId,
            CurrentUser user,
            @RequestParam(required = false) RegistrationStatus status,
            @RequestParam(required = false) UUID registrationTypeId,
            @RequestParam(required = false) String query,
            Pageable page) {
        return new PagedModel<>(organizerService.listOrganizerRegistrations(
                user.requireOrganizerId(), eventId, status, registrationTypeId, query, page));
    }

    @GetMapping("/organizer/events/{eventId}/registrations/export.csv")
    public ResponseEntity<String> exportOrganizerRegistrations(@PathVariable UUID eventId, CurrentUser user) {
        String csv = organizerService.exportOrganizerRegistrations(user.requireOrganizerId(), eventId);
        ContentDisposition attachment = ContentDisposition.attachment()
                .filename("qeue-event-" + eventId + "-registrations.csv")
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment.toString())
                .contentType(TEXT_CSV)
                .body(csv);
    }

    @GetMapping("/organizer/events/{eventId}/registrations/{registrationId}")
    public RegistrationResponseDTO getOrganizerRegistration(@PathVariable UUID eventId,
                                                            @PathVariable UUID registrationId,
                                                            CurrentUser user) {
        return organizerService.getOrganizerRegistration(user.requireOrganizerId(), eventId, registrationId);
    }
}
