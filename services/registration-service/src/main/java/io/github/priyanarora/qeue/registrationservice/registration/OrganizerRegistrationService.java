package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.InventoryAccess;
import io.github.priyanarora.qeue.registrationservice.web.Paging;

import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import java.util.stream.Stream;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/** An organizer reads and exports the registrations of their own event. */
@Service
class OrganizerRegistrationService {
    private static final String CSV_HEADER = "registrationId,eventId,attendeeEmail,attendeeDisplayName,"
            + "registrationType,status,checkInStatus,registeredAt,cancelledAt,checkedInAt,answers\n";
    // Spreadsheets run a cell that starts with one of these as a formula, and some also split cells at a semicolon
    private static final Pattern FORMULA_START = Pattern.compile("(^|;)([\\s\"]*[=+\\-@\\t\\r＝＋－＠])");
    // Rows read and written per round, matching the cursor fetch size
    private static final int EXPORT_WINDOW = 100;

    private final RegistrationRepository registrationRepository;
    private final InventoryAccess inventoryAccess;
    private final RegistrationResponses responses;
    private final EntityManager entityManager;

    public OrganizerRegistrationService(RegistrationRepository registrationRepository,
                                        InventoryAccess inventoryAccess,
                                        RegistrationResponses responses,
                                        EntityManager entityManager) {
        this.registrationRepository = registrationRepository;
        this.inventoryAccess = inventoryAccess;
        this.responses = responses;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public Page<RegistrationResponseDTO> listOrganizerRegistrations(
            UUID organizerId,
            UUID eventId,
            RegistrationStatus status,
            UUID registrationTypeId,
            String query,
            Pageable page) {
        EventInventory inventory = inventoryAccess.findOwned(organizerId, eventId);
        String normalizedQuery = StringUtils.hasText(query) ? query.toLowerCase(Locale.ROOT) : "";
        Pageable newestFirst = Paging.fixedOrder(page, RegistrationRepository.NEWEST_FIRST);
        Page<Registration> registrations = registrationRepository
                .findForOrganizer(eventId, status, registrationTypeId, normalizedQuery, newestFirst);
        return new PageImpl<>(responses.toResponses(registrations.getContent(), id -> inventory),
                newestFirst, registrations.getTotalElements());
    }

    @Transactional(readOnly = true)
    public RegistrationResponseDTO getOrganizerRegistration(UUID organizerId, UUID eventId, UUID registrationId) {
        EventInventory inventory = inventoryAccess.findOwned(organizerId, eventId);
        Registration registration = registrationRepository.findByIdAndEventId(registrationId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration not found"));
        return responses.toResponse(registration, inventory);
    }

    @Transactional(readOnly = true)
    public EventInventory findOwnedEvent(UUID organizerId, UUID eventId) {
        return inventoryAccess.findOwned(organizerId, eventId);
    }

    /** Writes the CSV one window of rows at a time, clearing each window from the persistence context. */
    @Transactional(readOnly = true)
    public void writeCsv(EventInventory inventory, OutputStream output) throws IOException {
        Writer writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write(CSV_HEADER);

        try (Stream<Registration> rows = registrationRepository.streamByEventId(inventory.getEventId())) {
            Iterator<List<Registration>> windows = rows.gather(Gatherers.windowFixed(EXPORT_WINDOW)).iterator();

            while (windows.hasNext()) {
                for (RegistrationResponseDTO registration : responses.toResponses(windows.next(), id -> inventory)) {
                    writer.write(csvLine(registration));
                }

                writer.flush();
                entityManager.clear();
            }
        }

        writer.flush();
    }

    private String csvLine(RegistrationResponseDTO registration) {
        String answers = registration.answers().stream()
                .map(answer -> answer.questionId() + "=" + Objects.toString(answer.answerText(), ""))
                .collect(Collectors.joining("; "));
        return Stream.of(registration.registrationId(), registration.eventId(), registration.attendeeEmail(),
                        registration.attendeeDisplayNameSnapshot(), registration.registrationTypeNameSnapshot(),
                        registration.status(), registration.checkInStatus(), registration.createdAt(),
                        registration.cancelledAt(), registration.checkedInAt(), answers)
                .map(this::cell)
                .collect(Collectors.joining(",", "", "\n"));
    }

    private String cell(Object value) {
        String text = FORMULA_START.matcher(Objects.toString(value, "")).replaceAll("$1'$2");
        // A tab or line break left in the text could split the cell
        String oneCell = text.replace("\t", " ").replace("\r", " ").replace("\n", " ");
        return "\"" + oneCell.replace("\"", "\"\"") + "\"";
    }
}
