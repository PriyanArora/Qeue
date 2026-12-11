package io.github.priyanarora.qeue.registrationservice.ticket;

import io.github.priyanarora.qeue.registrationservice.web.CurrentUser;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
class TicketController {
    private final TicketService ticketService;

    TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @GetMapping("/me/registrations/{registrationId}/ticket")
    public ResponseEntity<TicketResponseDTO> getTicket(@PathVariable UUID registrationId, CurrentUser user) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ticketService.getTicket(registrationId, user.requireAttendeeId()));
    }

    @PostMapping("/organizer/events/{eventId}/check-in")
    public CheckInResponseDTO checkIn(@PathVariable UUID eventId,
                                      CurrentUser user,
                                      @Valid @RequestBody CheckInRequestDTO request) {
        return ticketService.checkIn(user.requireOrganizerId(), eventId, request);
    }
}
