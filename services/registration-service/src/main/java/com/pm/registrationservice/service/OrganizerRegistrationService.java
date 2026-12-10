package com.pm.registrationservice.service;

import com.pm.registrationservice.dto.EventAnalyticsResponseDTO;
import com.pm.registrationservice.dto.RegistrationResponseDTO;
import com.pm.registrationservice.model.CheckInStatus;
import com.pm.registrationservice.model.EventInventory;
import com.pm.registrationservice.model.Registration;
import com.pm.registrationservice.model.RegistrationStatus;
import com.pm.registrationservice.repository.RegistrationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/** An organizer reads, exports and counts the registrations of their own event. */
@Service
public class OrganizerRegistrationService {
    private final RegistrationRepository registrationRepository;
    private final InventoryAccess inventoryAccess;
    private final RegistrationResponses responses;

    public OrganizerRegistrationService(RegistrationRepository registrationRepository,
                                        InventoryAccess inventoryAccess,
                                        RegistrationResponses responses) {
        this.registrationRepository = registrationRepository;
        this.inventoryAccess = inventoryAccess;
        this.responses = responses;
    }

    @Transactional(readOnly = true)
    public List<RegistrationResponseDTO> listOrganizerRegistrations(UUID organizerId,
                                                                    UUID eventId,
                                                                    RegistrationStatus status,
                                                                    UUID registrationTypeId,
                                                                    String query,
                                                                    RegistrationSort sort) {
        EventInventory inventory = inventoryAccess.findOwned(organizerId, eventId);
        String normalizedQuery = query == null ? "" : query.toLowerCase(Locale.ROOT);
        // ponytail: text match stays in memory to avoid LIKE escaping; move it into the query if events grow past a few thousand rows.
        List<Registration> registrations = registrationRepository.findForOrganizer(eventId, status, registrationTypeId, sort.sort())
                .stream()
                .filter(registration -> normalizedQuery.isBlank()
                        || registration.getAttendeeEmail().toLowerCase(Locale.ROOT).contains(normalizedQuery)
                        || registration.getAttendeeDisplayNameSnapshot().toLowerCase(Locale.ROOT).contains(normalizedQuery))
                .toList();
        return responses.toResponses(registrations, id -> inventory);
    }

    @Transactional(readOnly = true)
    public RegistrationResponseDTO getOrganizerRegistration(UUID organizerId, UUID eventId, UUID registrationId) {
        EventInventory inventory = inventoryAccess.findOwned(organizerId, eventId);
        Registration registration = registrationRepository.findByIdAndEventId(registrationId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found"));
        return responses.toResponse(registration, inventory);
    }

    @Transactional(readOnly = true)
    public String exportOrganizerRegistrations(UUID organizerId, UUID eventId) {
        EventInventory inventory = inventoryAccess.findOwned(organizerId, eventId);
        List<RegistrationResponseDTO> registrations = responses.toResponses(registrationRepository.findByEventIdOrderByCreatedAtDesc(eventId), id -> inventory);
        StringBuilder csv = new StringBuilder();
        csv.append("registrationId,eventId,attendeeEmail,attendeeDisplayName,registrationType,status,checkInStatus,registeredAt,cancelledAt,checkedInAt,answers\n");
        for (RegistrationResponseDTO registration : registrations) {
            csv.append(csv(registration.registrationId()));
            csv.append(',').append(csv(registration.eventId()));
            csv.append(',').append(csv(registration.attendeeEmail()));
            csv.append(',').append(csv(registration.attendeeDisplayNameSnapshot()));
            csv.append(',').append(csv(registration.registrationTypeNameSnapshot()));
            csv.append(',').append(csv(registration.status()));
            csv.append(',').append(csv(registration.checkInStatus()));
            csv.append(',').append(csv(registration.createdAt()));
            csv.append(',').append(csv(registration.cancelledAt()));
            csv.append(',').append(csv(registration.checkedInAt()));
            csv.append(',').append(csv(registration.answers().stream()
                    .map(answer -> answer.questionId() + "=" + Objects.toString(answer.answerText(), ""))
                    .collect(Collectors.joining("; "))));
            csv.append('\n');
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public EventAnalyticsResponseDTO analytics(UUID organizerId, UUID eventId) {
        EventInventory inventory = inventoryAccess.findOwned(organizerId, eventId);
        long confirmed = registrationRepository.countByEventIdAndStatus(eventId, RegistrationStatus.CONFIRMED);
        long cancelled = registrationRepository.countByEventIdAndStatus(eventId, RegistrationStatus.CANCELLED);
        long checkIns = registrationRepository.countByEventIdAndCheckInStatus(eventId, CheckInStatus.CHECKED_IN);
        return new EventAnalyticsResponseDTO(
                inventory.getCapacity(),
                confirmed,
                cancelled,
                Math.max(0, inventory.getCapacity() - confirmed),
                checkIns,
                Math.max(0, confirmed - checkIns),
                registrationRepository.countConfirmedByType(eventId)
        );
    }

    private String csv(Object value) {
        String text = value == null ? "" : value.toString();
        // A leading = + - @ tab or CR makes spreadsheets run the cell as a formula.
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + "\"";
    }
}
