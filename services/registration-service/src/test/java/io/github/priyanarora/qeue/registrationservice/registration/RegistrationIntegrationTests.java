package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventory;
import io.github.priyanarora.qeue.registrationservice.outbox.OutboxStatus;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxMessage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class RegistrationIntegrationTests extends RegistrationIntegrationTest {
    // Each row breaks one constraint, on every row of the table, inside a transaction that never commits
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "registrations | status = 'PENDING'",
            "registrations | check_in_status = 'MAYBE'",
            "registrations | ticket_code_hash = null",
            "registrations | registration_type_id = gen_random_uuid()",
            "event_inventory | event_status = 'DRAFT'",
            "event_inventory | capacity = 0",
            "event_inventory | organizer_id = null",
            "event_inventory | venue_name = null",
            "event_inventory | timezone = null",
            "registration_question_inventory | question_type = 'ESSAY'",
            "registration_type_inventory | capacity = 0",
            "survey_answers | rating_value = 6",
            "survey_answers | answer_text = 'Both'",
            "survey_submissions | event_id = gen_random_uuid()",
            "survey_question_inventory | question_type = 'ESSAY'",
            "registration_outbox_messages | status = 'LOST'"
    })
    void databaseRejectsInvalidRegistrationRow_CAP26(String table, String change) throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Constraint Rows", 5,
                Map.of("registrationTypes", List.of(Map.of("registrationTypeId", typeId, "name", "General",
                        "capacity", 5)),
                        "registrationQuestions", List.of(textQuestion(UUID.randomUUID(), false)))));
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId,
                List.of(surveyQuestion(questionId, true, "RATING_1_TO_5"))));
        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "rows@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("idempotencyKey", "rows",
                                "registrationTypeId", typeId)))))
                .hasStatus(HttpStatus.CREATED);
        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "rows@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers",
                                List.of(Map.of("questionId", questionId, "ratingValue", 4)))))))
                .hasStatus(HttpStatus.CREATED);

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbcTemplate.update("update " + table + " set " + change);
        })).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void myRegistrationsListsOnlyTheCallersOwn_CAP33() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeA = UUID.randomUUID();
        UUID attendeeB = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        UUID registrationA = registerAndReadId(eventId, attendeeA, "list-a@example.com", "list-a");
        registerAndReadId(eventId, attendeeB, "list-b@example.com", "list-b");

        assertThat(mvc.perform(get("/api/me/registrations")
                        .headers(attendeeHeaders(attendeeA, "list-a@example.com"))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content[*].registrationId",
                        value -> assertThat(value).asArray().containsExactly(registrationA.toString()))
                .hasPathSatisfying("$.page.totalElements", value -> assertThat(value).isEqualTo(1));
    }

    @Test
    void rejectsRegistrationRouteWithoutAttendeeRole() throws Exception {
        UUID eventId = UUID.randomUUID();
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-User-Id", UUID.randomUUID().toString());
        headers.add("X-User-Email", "organizer@example.com");
        headers.add("X-User-Name", "Organizer");
        headers.add("X-User-Role", "ORGANIZER");

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(headers)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("wrong-role-" + eventId))))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Attendee role is required"));
    }

    @Test
    void enforcesUniqueActiveRegistrationRule() {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 10, 0, EventStatus.PUBLISHED));
        registrationRepository.saveAndFlush(registration(eventId, attendeeId, "one"));

        assertThatThrownBy(() -> registrationRepository.saveAndFlush(registration(eventId, attendeeId, "two")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void registersWhenCapacityAvailableAndWritesOutbox() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 2, 0, EventStatus.PUBLISHED));

        String response = assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(ATTENDEE_ID, ATTENDEE_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("available-" + eventId))))
                .hasStatus(HttpStatus.CREATED)
                .satisfies(result -> assertThat(result).bodyJson()
                        .hasPathSatisfying("$.eventId", value -> assertThat(value).isEqualTo(eventId.toString()))
                        .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CONFIRMED")))
                .actual().getResponse().getContentAsString();
        UUID registrationId = UUID.fromString(objectMapper.readTree(response).get("registrationId").asText());

        assertThat(registrationRepository.findById(registrationId).orElseThrow().getAttendeeDisplayNameSnapshot())
                .isEqualTo(ATTENDEE_NAME);
        EventInventory updated = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(updated.getConfirmedCount()).isEqualTo(1);

        assertThat(outboxMessage(registrationId, "RegistrationConfirmed")
                .orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);
    }

    @Test
    void rejectsSoldOutEvent() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 1, 1, EventStatus.PUBLISHED));

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "soldout@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("soldout-" + eventId))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Event is sold out"));
    }

    @Test
    void rejectsCancelledEvent() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 10, 0, EventStatus.CANCELLED));

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "cancelled@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("cancelled-" + eventId))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Event is not available for registration"));
    }

    @Test
    void rejectsDuplicateRegistrationForDifferentIdempotencyKey() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 10, 0, EventStatus.PUBLISHED));

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "duplicate@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("duplicate-one"))))
                .hasStatus(HttpStatus.CREATED);

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "duplicate@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("duplicate-two"))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Attendee is already registered for this event"));
    }

    @Test
    void returnsSameRegistrationForRepeatedIdempotencyKey() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 10, 0, EventStatus.PUBLISHED));

        String firstResponse = assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "idempotent@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("same-key"))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();

        String secondResponse = assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "idempotent@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("same-key"))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(secondResponse).get("registrationId").asText())
                .isEqualTo(objectMapper.readTree(firstResponse).get("registrationId").asText());
    }

    @Test
    void concurrentRegistrationsDoNotExceedCapacity_CAP3() {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 1, 0, EventStatus.PUBLISHED));

        List<Boolean> results = lockRaces().runWhileLocked(
                () -> lockEvent(eventId),
                2,
                () -> tryRegister(eventId, UUID.randomUUID(), "concurrent@example.com", UUID.randomUUID().toString(),
                        null)
        );

        assertThat(results).containsExactlyInAnyOrder(true, false);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void releaseThatWouldGoBelowZeroFailsInsteadOfClamping_CAP15() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "drifted@example.com", "drifted");
        jdbcTemplate.update("update event_inventory set confirmed_count = 0 where event_id = ?", eventId);

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", registrationId)
                        .headers(attendeeHeaders(attendeeId, "drifted@example.com"))))
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);

        assertThat(registrationRepository.findById(registrationId).orElseThrow().getStatus())
                .isEqualTo(RegistrationStatus.CONFIRMED);
        assertThat(outboxRows(registrationId, "RegistrationCancelled")).isZero();
    }

    @Test
    void checkedInAttendeeCannotCancel_CAP30() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        String email = "checked-in-cancel@example.com";
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 3, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "General", 3));
        UUID registrationId = registrationService.register(eventId, new Attendee(attendeeId, email, email),
                new RegistrationRequestDTO("checked-in-cancel", typeId, List.of())).registrationId();
        assertThat(checkIn(organizerId, eventId, readTicketCode(registrationId, attendeeId, email))).hasStatusOk();

        assertThat(cancelAsAttendee(registrationId, attendeeId, email))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Checked-in registrations cannot be cancelled"));

        assertThat(registrationRepository.findById(registrationId).orElseThrow().getStatus())
                .isEqualTo(RegistrationStatus.CONFIRMED);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
        assertThat(typeInventoryRepository.findById(typeId).orElseThrow().getConfirmedCount()).isEqualTo(1);
        assertThat(outboxRows(registrationId, "RegistrationCancelled")).isZero();
    }

    @Test
    void endedEventRegistrationCannotBeCancelled_CAP31() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID stayerId = UUID.randomUUID();
        UUID leaverId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));
        UUID stayer = registerAndReadId(eventId, stayerId, "ended-stayer@example.com", "ended-stayer");
        UUID leaver = registerAndReadId(eventId, leaverId, "ended-leaver@example.com", "ended-leaver");
        assertThat(cancelAsAttendee(leaver, leaverId, "ended-leaver@example.com")).hasStatusOk();
        endEvent(eventId);

        assertThat(cancelAsAttendee(stayer, stayerId, "ended-stayer@example.com"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Event has ended"));
        assertThat(cancelAsAttendee(leaver, leaverId, "ended-leaver@example.com"))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));

        assertThat(registrationRepository.findById(stayer).orElseThrow().getStatus())
                .isEqualTo(RegistrationStatus.CONFIRMED);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
        assertThat(outboxRows(stayer, "RegistrationCancelled")).isZero();
        assertThat(outboxRows(leaver, "RegistrationCancelled")).isEqualTo(1);
    }

    @Test
    void cancelsOwnedRegistrationAndWritesOutbox() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));

        String registerResponse = assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "cancel-own@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("cancel-own"))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        UUID registrationId = UUID.fromString(objectMapper.readTree(registerResponse).get("registrationId").asText());

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", registrationId)
                        .headers(attendeeHeaders(attendeeId, "cancel-own@example.com"))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(0);
        RegistrationOutboxMessage cancelled = outboxMessage(registrationId, "RegistrationCancelled").orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(objectMapper.readTree(cancelled.getPayloadJson()).get("reason").asText()).isEqualTo("ATTENDEE");
    }

    @Test
    void repeatCancelReturnsUnchangedRegistration_CAP15() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "cancel-twice@example.com", "cancel-twice");
        String first = assertThat(cancelAsAttendee(registrationId, attendeeId, "cancel-twice@example.com"))
                .hasStatusOk()
                .actual().getResponse().getContentAsString();
        String firstCancelledAt = objectMapper.readTree(first).get("cancelledAt").asText();

        assertThat(cancelAsAttendee(registrationId, attendeeId, "cancel-twice@example.com"))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"))
                .hasPathSatisfying("$.cancelledAt", value -> assertThat(value).isEqualTo(firstCancelledAt));
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
        assertThat(outboxRows(registrationId, "RegistrationCancelled")).isEqualTo(1);
    }

    @Test
    void attendeeCancelsWithPost_CAP13() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "cancel-post@example.com", "cancel-post");

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", registrationId)
                        .headers(attendeeHeaders(attendeeId, "cancel-post@example.com"))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.registrationId", value -> assertThat(value).isEqualTo(registrationId.toString()))
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));
    }

    @Test
    void allowsNewRegistrationAfterCancellationAndCanCancelAgain() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));

        UUID firstRegistrationId = registerAndReadId(eventId, attendeeId, "repeat-cancel@example.com", "repeat-first");

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", firstRegistrationId)
                        .headers(attendeeHeaders(attendeeId, "repeat-cancel@example.com"))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));

        UUID secondRegistrationId = registerAndReadId(eventId, attendeeId, "repeat-cancel@example.com",
                "repeat-second");

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", secondRegistrationId)
                        .headers(attendeeHeaders(attendeeId, "repeat-cancel@example.com"))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(0);
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "GET,  /api/me/registrations/{id}/ticket",
            "POST, /api/registrations/{id}/cancel"
    })
    void otherAttendeesRegistrationIsNotFound_CAP25(HttpMethod method, String path) throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, UUID.randomUUID(), "owner@example.com", "owner-key");
        String missingDetail = objectMapper.readTree(mvc.perform(request(method, path, UUID.randomUUID())
                        .headers(attendeeHeaders(UUID.randomUUID(), "other@example.com")))
                .getResponse().getContentAsString()).get("detail").asText();

        assertThat(mvc.perform(request(method, path, registrationId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "other@example.com"))))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(missingDetail));

        assertThat(registrationRepository.findById(registrationId).orElseThrow().getStatus())
                .isEqualTo(RegistrationStatus.CONFIRMED);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
    }

    /** The registration types a type check can pick from. */
    private record TypeChoices(UUID otherEvents, UUID inactive) {
    }

    static Stream<Arguments> unavailableTypes() {
        Function<TypeChoices, UUID> otherEvents = TypeChoices::otherEvents;
        Function<TypeChoices, UUID> inactive = TypeChoices::inactive;
        Function<TypeChoices, UUID> missing = choices -> null;
        return Stream.of(
                Arguments.of("OTHER_EVENT", otherEvents, 409, "Registration type is not available"),
                Arguments.of("INACTIVE", inactive, 409, "Registration type is not available"),
                Arguments.of("MISSING", missing, 400, "Registration type is required"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unavailableTypes")
    void registrationNeedsAnActiveTypeOfThisEvent(String typeCase,
                                                  Function<TypeChoices, UUID> pick,
                                                  int expectedStatus,
                                                  String expectedDetail) throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, UUID.randomUUID(), "Standard", 5));
        RegistrationTypeInventory inactive = typeInventory(eventId, UUID.randomUUID(), "Retired", 5);
        inactive.setActive(false);
        typeInventoryRepository.saveAndFlush(inactive);
        UUID otherEventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(otherEventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        RegistrationTypeInventory otherEvents = typeInventoryRepository.saveAndFlush(typeInventory(otherEventId,
                UUID.randomUUID(), "Elsewhere", 5));
        Map<String, Object> body = new HashMap<>(Map.of("idempotencyKey", "type-" + eventId));
        body.put("registrationTypeId", pick.apply(new TypeChoices(otherEvents.getRegistrationTypeId(),
                inactive.getRegistrationTypeId())));

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "typed@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))))
                .hasStatus(expectedStatus)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(expectedDetail));

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
    }

    @Test
    void registrationTypeCapacityIsEnforcedUnderConcurrentRegistrations_CAP4() {
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 2, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "Student", 1));

        List<Boolean> results = lockRaces().runWhileLocked(
                () -> lockEvent(eventId),
                2,
                () -> tryRegister(eventId, UUID.randomUUID(), "type@example.com", UUID.randomUUID().toString(), typeId)
        );

        assertThat(results).containsExactlyInAnyOrder(true, false);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
        assertThat(typeInventoryRepository.findById(typeId).orElseThrow().getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void concurrentCancelsOfOneRegistrationFreeOneSeat() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, UUID.randomUUID(), "stays@example.com", "double-cancel-other");
        UUID registrationId = registerAndReadId(eventId, attendeeId, "double-cancel@example.com", "double-cancel");

        List<RegistrationStatus> results = lockRaces().runWhileLocked(
                () -> lockEvent(eventId),
                2,
                () -> registrationService.cancel(registrationId, attendeeId).status()
        );

        assertThat(results).containsExactly(RegistrationStatus.CANCELLED, RegistrationStatus.CANCELLED);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
        assertThat(outboxRows(registrationId, "RegistrationCancelled")).isEqualTo(1);
    }

    @Test
    void rejectsIdempotencyKeyReusedOnAnotherEvent() throws Exception {
        UUID firstEventId = UUID.randomUUID();
        UUID secondEventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(firstEventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        inventoryRepository.saveAndFlush(inventory(secondEventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(firstEventId, attendeeId, "reused-key@example.com", "reused-key");

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", secondEventId)
                        .headers(attendeeHeaders(attendeeId, "reused-key@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("reused-key"))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Idempotency key was already used for another event"));
    }

    @Test
    void rejectsTooManyAnswersOutOfRangeRatingAndMissingSurveyAnswers() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        List<Map<String, Object>> fiftyOneAnswers = IntStream.range(0, 51)
                .mapToObj(i -> Map.<String, Object>of("questionId", UUID.randomUUID(), "answerText", "a"))
                .toList();

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "many-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("idempotencyKey", "many-answers", "answers",
                                fiftyOneAnswers)))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.answers",
                        value -> assertThat(value).isEqualTo("At most 50 answers are allowed"));

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, UUID.randomUUID())
                        .headers(attendeeHeaders(UUID.randomUUID(), "many-survey-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", fiftyOneAnswers)))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.answers",
                        value -> assertThat(value).isEqualTo("At most 50 answers are allowed"));

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, UUID.randomUUID())
                        .headers(attendeeHeaders(UUID.randomUUID(), "rating@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", List.of(Map.of("questionId",
                                UUID.randomUUID(), "ratingValue", 6)))))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields['answers[0].ratingValue']",
                        value -> assertThat(value).isEqualTo("Rating must be between 1 and 5"));

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, UUID.randomUUID())
                        .headers(attendeeHeaders(UUID.randomUUID(), "no-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.answers", value -> assertThat(value).isEqualTo("Answers are required"));
    }

    @Test
    void nullAnswerElementsAreBadRequestsNotServerErrors() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        List<Map<String, Object>> nullAnswer = Collections.singletonList(null);

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("idempotencyKey", UUID.randomUUID().toString(),
                                "answers", nullAnswer)))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields['answers[0]']",
                        value -> assertThat(value).isEqualTo("Answer cannot be null"));

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "survey-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", nullAnswer)))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields['answers[0]']",
                        value -> assertThat(value).isEqualTo("Answer cannot be null"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void blankOptionalAnswerRoundTripsAsNull_CAP22(String answerText) throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Blank Answer Lab", 10,
                Map.of(
                "organizerId", organizerId,
                "registrationQuestions", List.of(textQuestion(questionId, false)))));
        Map<String, Object> answer = new HashMap<>();
        answer.put("questionId", questionId);
        answer.put("answerText", answerText);

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "blank-answer@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "idempotencyKey", UUID.randomUUID().toString(), "answers", List.of(answer))))))
                .hasStatus(HttpStatus.CREATED);

        assertThat(mvc.perform(get("/api/me/registrations")
                        .headers(attendeeHeaders(attendeeId, "blank-answer@example.com"))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content[0].answers[0].answerText", value -> assertThat(value).isNull());
        assertThat(jdbcTemplate.queryForList("select answer_text from registration_answers where question_id = ?",
                String.class, questionId))
                .containsExactly((String) null);
        String csv = assertThat(mvc.get().uri("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .hasStatusOk()
                .actual().getResponse().getContentAsString();
        assertThat(csv).contains(questionId + "=").doesNotContain(questionId + "=null");
    }

    @Test
    void answersMustBeTheEventsQuestionsAndCoverEveryRequiredOne() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID requiredId = UUID.randomUUID();
        UUID optionalId = UUID.randomUUID();
        UUID otherEventQuestionId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Questions Lab", 10, Map.of(
                "registrationQuestions", List.of(textQuestion(requiredId, true),
                        textQuestion(optionalId, false)))));
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", UUID.randomUUID(), "Other Lab", 10,
                Map.of(
                "registrationQuestions", List.of(textQuestion(otherEventQuestionId, false)))));

        assertBadRequest(registerWithAnswers(eventId, List.of(Map.of("questionId", optionalId, "answerText", "Tea"))),
                "Every required question needs an answer");
        assertBadRequest(registerWithAnswers(eventId, List.of(Map.of("questionId", requiredId, "answerText", "  "))),
                "Every required question needs an answer");
        assertBadRequest(registerWithAnswers(eventId, List.of(
                Map.of("questionId", requiredId, "answerText", "Vegan"),
                Map.of("questionId", otherEventQuestionId, "answerText", "x"))),
                        "Question does not belong to this event");
        assertThat(registerWithAnswers(eventId, List.of(Map.of("questionId", requiredId, "answerText", "Vegan"))))
                .hasStatus(HttpStatus.CREATED);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void answersOverTheTotalLengthAreRejected_CAP11() throws Exception {
        UUID eventId = UUID.randomUUID();
        List<UUID> questionIds = Stream.generate(UUID::randomUUID).limit(6).toList();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Long Answers Lab", 10,
                Map.of("registrationQuestions", questionIds.stream().map(id -> textQuestion(id, false)).toList())));
        List<Map<String, Object>> answers = questionIds.stream()
                .map(id -> Map.<String, Object>of("questionId", id, "answerText", "a".repeat(4000)))
                .toList();

        assertBadRequest(registerWithAnswers(eventId, answers), "Answers cannot exceed 20000 characters in total");
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
        assertThat(registerWithAnswers(eventId, answers.subList(0, 5))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void registrationsPerDayAreLimited_CAP34() throws Exception {
        UUID attendeeId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        saveTwentyRegistrations(attendeeId, Instant.now().minus(Duration.ofHours(23)));
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));

        assertThat(register(eventId, attendeeId, "daily@example.com", "daily-over", List.of()))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("At most 20 registrations are allowed in 24 hours. Try again later.");

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
        assertThat(mvc.perform(get("/api/me/registrations")
                        .headers(attendeeHeaders(attendeeId, "daily@example.com"))))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.page.totalElements").isEqualTo(20);
    }

    @Test
    void registrationsOlderThanADayDoNotCountTowardsTheLimit_CAP34() throws Exception {
        UUID attendeeId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        saveTwentyRegistrations(attendeeId, Instant.now().minus(Duration.ofHours(25)));
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));

        assertThat(register(eventId, attendeeId, "daily@example.com", "daily-next", List.of()))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void replayIsNotRefusedByTheDailyLimit_CAP34() throws Exception {
        UUID attendeeId = UUID.randomUUID();
        Registration original = saveTwentyRegistrations(attendeeId, Instant.now());

        assertThat(register(original.getEventId(), attendeeId, "daily@example.com", "daily-confirmed", List.of()))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .extractingPath("$.registrationId").isEqualTo(original.getId().toString());
    }

    @Test
    void registrationResponseCarriesEventTimezone_CAP29() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Zoned Lab", 10,
                Map.of("timezone", "America/Halifax")));

        assertThat(register(eventId, attendeeId, "zoned@example.com", "zoned-" + eventId, List.of()))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson().extractingPath("$.timezone").isEqualTo("America/Halifax");
        assertThat(mvc.perform(get("/api/me/registrations").headers(attendeeHeaders(attendeeId, "zoned@example.com"))))
                .hasStatusOk()
                .bodyJson().extractingPath("$.content[0].timezone").isEqualTo("America/Halifax");
    }

    @ParameterizedTest
    @CsvSource({"YES_NO, banana", "YES_NO, yes", "RATING_1_TO_5, 6", "RATING_1_TO_5, banana"})
    void registrationAnswerOfWrongTypeIsRejected_CAP11(String questionType, String answer) throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID questionId = publishWithOneQuestion(eventId, questionType);

        assertBadRequest(registerWithAnswers(eventId, List.of(Map.of("questionId", questionId, "answerText", answer))),
                "Answer does not fit its question type");
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"YES_NO, YES", "YES_NO, NO", "RATING_1_TO_5, 1", "RATING_1_TO_5, 3", "TEXT, banana",
            "LONG_TEXT, banana"})
    void registrationAnswerOfMatchingTypeIsAccepted_CAP11(String questionType, String answer) throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID questionId = publishWithOneQuestion(eventId, questionType);

        assertThat(registerWithAnswers(eventId, List.of(Map.of("questionId", questionId, "answerText", answer))))
                .hasStatus(HttpStatus.CREATED);
    }

    @Test
    void registrationClosesOnceTheEventHasStarted() throws Exception {
        UUID eventId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED);
        inventory.setStartsAt(Instant.now().minusSeconds(60));
        inventoryRepository.saveAndFlush(inventory);

        assertThat(mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "late@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("late-" + eventId))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Registration is closed"));
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
    }

    /** Saves 19 cancelled registrations and a confirmed one with the key daily-confirmed, which it returns. */
    private Registration saveTwentyRegistrations(UUID attendeeId, Instant registeredAt) {
        UUID eventId = UUID.randomUUID();
        Attendee attendee = new Attendee(attendeeId, "daily@example.com", "Daily");
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 1, EventStatus.PUBLISHED));
        List<Registration> cancelled = IntStream.range(0, 19)
                .mapToObj(i -> Registration.confirm(eventId, attendee, Optional.empty(), "daily-" + i, ticketCodes,
                        registeredAt))
                .toList();
        cancelled.forEach(registration -> registration.cancelWithEvent(registeredAt));
        registrationRepository.saveAllAndFlush(cancelled);
        return registrationRepository.saveAndFlush(Registration.confirm(eventId, attendee, Optional.empty(),
                "daily-confirmed", ticketCodes, registeredAt));
    }

    private UUID publishWithOneQuestion(UUID eventId, String questionType) throws Exception {
        UUID questionId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Typed Lab", 10, Map.of(
                "registrationQuestions", List.of(Map.of("questionId", questionId, "required", true,
                        "questionType", questionType)))));
        return questionId;
    }

    private MvcTestResult registerWithAnswers(UUID eventId, List<Map<String, Object>> answers) {
        return register(eventId, UUID.randomUUID(), "answers@example.com", UUID.randomUUID().toString(), answers);
    }
}
