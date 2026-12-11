package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.InventoryAccess;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/** An organizer reads and exports the registrations of their own event. */
@Service
class OrganizerRegistrationService {
    private static final String CSV_HEADER = "registrationId,eventId,attendeeEmail,attendeeDisplayName,"
            + "registrationType,status,checkInStatus,registeredAt,cancelledAt,checkedInAt,answers\n";
    // A leading = + - @ tab or CR makes spreadsheets run the cell as a formula
    private static final String FORMULA_PREFIXES = "=+-@\t\r";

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
    public List<RegistrationResponseDTO> listOrganizerRegistrations(
            UUID organizerId,
            UUID eventId,
            RegistrationStatus status,
            UUID registrationTypeId,
            String query,
            RegistrationSort sort) {
        EventInventory inventory = inventoryAccess.findOwned(organizerId, eventId);
        String normalizedQuery = query == null ? "" : query.toLowerCase(Locale.ROOT);
        // ponytail: text match stays in memory to avoid LIKE escaping, move it into the query past a few thousand rows
        List<Registration> registrations = registrationRepository
                .findForOrganizer(eventId, status, registrationTypeId, sort.sort())
                .stream()
                .filter(registration -> normalizedQuery.isBlank()
                        || registration.getAttendeeEmail().toLowerCase(Locale.ROOT).contains(normalizedQuery)
                        || registration.getAttendeeDisplayNameSnapshot().toLowerCase(Locale.ROOT)
                                .contains(normalizedQuery))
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
        List<Registration> rows = registrationRepository.findByEventIdOrderByCreatedAtDesc(eventId);
        List<RegistrationResponseDTO> registrations = responses.toResponses(rows, id -> inventory);
        StringBuilder csv = new StringBuilder();
        csv.append(CSV_HEADER);

        for (RegistrationResponseDTO registration : registrations) {
            csv.append(cell(registration.registrationId()));
            csv.append(',').append(cell(registration.eventId()));
            csv.append(',').append(cell(registration.attendeeEmail()));
            csv.append(',').append(cell(registration.attendeeDisplayNameSnapshot()));
            csv.append(',').append(cell(registration.registrationTypeNameSnapshot()));
            csv.append(',').append(cell(registration.status()));
            csv.append(',').append(cell(registration.checkInStatus()));
            csv.append(',').append(cell(registration.createdAt()));
            csv.append(',').append(cell(registration.cancelledAt()));
            csv.append(',').append(cell(registration.checkedInAt()));
            csv.append(',').append(cell(registration.answers().stream()
                    .map(answer -> answer.questionId() + "=" + Objects.toString(answer.answerText(), ""))
                    .collect(Collectors.joining("; "))));
            csv.append('\n');
        }

        return csv.toString();
    }

    private String cell(Object value) {
        String text = value == null ? "" : value.toString();

        if (!text.isEmpty() && FORMULA_PREFIXES.indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }

        return "\"" + text.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + "\"";
    }
}
