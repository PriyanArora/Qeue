package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class OrganizerRegistrationIntegrationTests extends RegistrationIntegrationTest {
    // Several full export windows plus one row
    private static final int EXPORT_ROWS = 1001;
    private static final String INSERT_REGISTRATION = "insert into registrations (id, event_id, attendee_id, "
            + "attendee_email, attendee_display_name_snapshot, status, check_in_status, ticket_code_hash, "
            + "idempotency_key, created_at) values (?, ?, ?, ?, ?, 'CONFIRMED', 'NOT_CHECKED_IN', ?, ?, ?)";
    private static final String INSERT_FIXED_REGISTRATION = "insert into registrations (id, event_id, attendee_id, "
            + "attendee_email, attendee_display_name_snapshot, registration_type_id, registration_type_name_snapshot, "
            + "status, check_in_status, ticket_code_hash, idempotency_key, created_at, cancelled_at) "
            + "values (?, ?, ?, ?, ?, ?, ?, ?, 'NOT_CHECKED_IN', ?, ?, ?, ?)";
    private static final Instant CSV_REGISTERED_AT = Instant.parse("2026-01-02T10:00:00Z");

    @Test
    void getOrganizerRegistrationReturnsTheRegistration_ERR8() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, UUID.randomUUID(), "detail@example.com", "detail-key");

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations/{registrationId}", eventId,
                        registrationId)
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.registrationId", value -> assertThat(value).isEqualTo(registrationId.toString()))
                .hasPathSatisfying("$.attendeeEmail", value -> assertThat(value).isEqualTo("detail@example.com"))
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CONFIRMED"));
    }

    @Test
    void organizerCanFilterAndExportRegistrationAnswers() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        EventInventory event = inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0,
                EventStatus.PUBLISHED));
        transactionTemplate.executeWithoutResult(status -> questionInventoryRepository.insertIfAbsent(questionId,
                eventId, false, "TEXT"));

        assertThat(register(eventId, UUID.randomUUID(), "zulu@example.com", "zulu-key", List.of()))
                .hasStatus(HttpStatus.CREATED);
        assertThat(register(eventId, UUID.randomUUID(), "alpha@example.com", "alpha-key", List.of(Map.of(
                "questionId", questionId,
                "answerText", "Vegetarian"
        )))).hasStatus(HttpStatus.CREATED);
        Registration cancelled = registration(eventId, attendee("beta@example.com"), "cancelled-key", Optional.empty());
        cancelled.cancel(event, Instant.now());
        registrationRepository.saveAndFlush(cancelled);
        UUID typeId = UUID.randomUUID();
        RegistrationTypeInventory vip = typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "VIP", 5));
        registrationRepository.saveAndFlush(
                registration(eventId, attendee("mike@example.com"), "vip-key", Optional.of(vip)));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("query", "example.com")
                        .queryParam("status", "CONFIRMED")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content[*].attendeeEmail",
                        value -> assertThat(value).asArray().containsExactly("mike@example.com", "alpha@example.com",
                                "zulu@example.com"))
                .hasPathSatisfying("$.content[1].answers[0].answerText",
                        value -> assertThat(value).isEqualTo("Vegetarian"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("registrationTypeId", typeId.toString())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content[*].attendeeEmail",
                        value -> assertThat(value).asArray().containsExactly("mike@example.com"));

        assertThat(mvc.get().uri("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .hasStatusOk()
                .hasHeader(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"qeue-event-" + eventId + "-registrations.csv\"")
                .satisfies(content -> assertThat(content.getResponse().getContentAsString()).contains(questionId
                        + "=Vegetarian"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "GET,  /registrations",
            "GET,  /registrations/export.csv",
            "GET,  /registrations/{id}",
            "POST, /check-in",
            "GET,  /analytics",
            "GET,  /surveys/{id}/responses"
    })
    void otherOrganizersEventIsNotFound_CAP25(HttpMethod method, String subPath) throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));

        assertThat(mvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId, UUID.randomUUID())
                        .headers(organizerHeaders(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ticketCode\":\"ANY-CODE\"}")))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Event not found"));
    }

    @Test
    void csvExportNeutralisesFormulaCells() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, UUID.randomUUID(), "=1+2@example.com", "formula-email");

        String csv = assertThat(mvc.get().uri("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .hasStatusOk()
                .actual().getResponse().getContentAsString();

        assertThat(csv).contains("\"'=1+2@example.com\"").doesNotContain("\"=1+2");
    }

    @Test
    void csvExportNeutralisesFormulaAfterSemicolon_CAP28() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        registerNamed(eventId, "x;=1+1");
        registerNamed(eventId, "x;\"=1+1\"");
        registerNamed(eventId, "＝1+1");

        String csv = assertThat(mvc.get().uri("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .hasStatusOk()
                .actual().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(csv).contains("\"x;'=1+1\"", "\"x;'\"\"=1+1\"\"\"", "\"'＝1+1\"");
    }

    @Test
    void csvExportTabNeverSplitsACell_CAP28() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        registerNamed(eventId, "x\t=1+1\ty");
        registerNamed(eventId, "x\t\t=1+1");

        String csv = assertThat(mvc.get().uri("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .hasStatusOk()
                .actual().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(csv).contains("\"x =1+1 y\"", "\"x  =1+1\"").doesNotContain("\t");
    }

    @Test
    void csvExportStreamsOneLinePerAttendeePlusHeader_CAP28() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, EXPORT_ROWS, 0, EventStatus.PUBLISHED));
        Instant createdAt = Instant.now();
        jdbcTemplate.batchUpdate(INSERT_REGISTRATION, IntStream.range(0, EXPORT_ROWS)
                .mapToObj(row -> new Object[] {UUID.randomUUID(), eventId, UUID.randomUUID(),
                        "export-" + row + "@example.com", "Export " + row, "hash-" + UUID.randomUUID(),
                        "export-" + row, Timestamp.from(createdAt.plusMillis(row))})
                .toList());

        MvcTestResult started = mvc.get().uri("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                .headers(organizerHeaders(organizerId))
                .asyncExchange();
        assertThat(started.getRequest().isAsyncStarted()).isTrue();

        String csv = mvc.get().uri("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                .headers(organizerHeaders(organizerId))
                .exchange()
                .getResponse().getContentAsString();
        List<String> lines = csv.lines().toList();

        assertThat(lines).hasSize(EXPORT_ROWS + 1);
        assertThat(lines.getFirst()).startsWith("registrationId,eventId,attendeeEmail");
        assertThat(lines.get(1)).contains("export-" + (EXPORT_ROWS - 1) + "@example.com");
    }

    @Test
    void csvExportHasExactHeaderRowsAndHeaders_CAP28() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        UUID confirmedId = UUID.randomUUID();
        UUID cancelledId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "VIP", 5));
        jdbcTemplate.update(INSERT_FIXED_REGISTRATION, confirmedId, eventId, UUID.randomUUID(),
                "csv-confirmed@example.com", "Csv Confirmed", typeId, "VIP", "CONFIRMED", "hash-" + confirmedId,
                "csv-confirmed", Timestamp.from(CSV_REGISTERED_AT), null);
        jdbcTemplate.update(INSERT_FIXED_REGISTRATION, cancelledId, eventId, UUID.randomUUID(),
                "csv-cancelled@example.com", "Csv Cancelled", null, null, "CANCELLED", "hash-" + cancelledId,
                "csv-cancelled", Timestamp.from(CSV_REGISTERED_AT.plusSeconds(3600)),
                Timestamp.from(CSV_REGISTERED_AT.plusSeconds(7200)));
        jdbcTemplate.update("insert into registration_answers (id, registration_id, question_id, answer_text, "
                + "created_at) values (?, ?, ?, 'Vegan', now())", UUID.randomUUID(), confirmedId, questionId);
        String expected = "registrationId,eventId,attendeeEmail,attendeeDisplayName,registrationType,status,"
                + "checkInStatus,registeredAt,cancelledAt,checkedInAt,answers\n"
                + "\"" + cancelledId + "\",\"" + eventId + "\",\"csv-cancelled@example.com\","
                + "\"Csv Cancelled\",\"\",\"CANCELLED\",\"NOT_CHECKED_IN\",\"2026-01-02T11:00:00Z\","
                + "\"2026-01-02T12:00:00Z\",\"\",\"\"\n"
                + "\"" + confirmedId + "\",\"" + eventId + "\",\"csv-confirmed@example.com\","
                + "\"Csv Confirmed\",\"VIP\",\"CONFIRMED\",\"NOT_CHECKED_IN\",\"2026-01-02T10:00:00Z\",\"\",\"\","
                + "\"" + questionId + "=Vegan\"\n";

        assertThat(mvc.get().uri("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .hasStatusOk()
                .hasContentType("text/csv")
                .hasHeader(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"qeue-event-" + eventId + "-registrations.csv\"")
                .satisfies(content -> assertThat(content.getResponse().getContentAsString()).isEqualTo(expected));
    }

    private void registerNamed(UUID eventId, String displayName) throws Exception {
        HttpHeaders headers = attendeeHeaders(UUID.randomUUID(), "named@example.com");
        headers.set("X-User-Name", URLEncoder.encode(displayName, StandardCharsets.UTF_8));

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(headers)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest(UUID.randomUUID().toString()))))
                .hasStatus(HttpStatus.CREATED);
    }

    private static Attendee attendee(String email) {
        return new Attendee(UUID.randomUUID(), email, email);
    }
}
