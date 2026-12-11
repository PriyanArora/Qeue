package io.github.priyanarora.qeue.registrationservice.ticket;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.registration.CheckInStatus;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class TicketIntegrationTests extends RegistrationIntegrationTest {
    // Well formed but held by no registration
    private static final String UNHELD_TICKET_CODE = "AAAAAAAAAAAAAAAA";

    @Test
    void cancelledRegistrationHasNoTicket() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 3, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, ownerId, "ticket-owner@example.com", "ticket-owner");
        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", registrationId)
                        .headers(attendeeHeaders(ownerId, "ticket-owner@example.com"))))
                .hasStatusOk();

        assertThat(mvc.perform(get("/api/me/registrations/{registrationId}/ticket", registrationId)
                        .headers(attendeeHeaders(ownerId, "ticket-owner@example.com"))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Only confirmed registrations have tickets"));
    }

    @Test
    void checkInUsesTicketCodeOnceAndRejectsCancelledRegistrations() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));

        UUID registrationId = registerAndReadId(eventId, attendeeId, "ticket@example.com", "ticket-key");
        String ticketResponse = assertThat(mvc.perform(get("/api/me/registrations/{registrationId}/ticket",
                registrationId)
                        .headers(attendeeHeaders(attendeeId, "ticket@example.com"))))
                .hasStatusOk()
                .actual().getResponse().getContentAsString();
        String ticketCode = objectMapper.readTree(ticketResponse).get("ticketCode").asText();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", ticketCode)))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.attendeeEmail", value -> assertThat(value).isEqualTo("ticket@example.com"))
                .hasPathSatisfying("$.checkedInAt", value -> assertThat(value).isNotEmpty())
                .hasPathSatisfying("$.firstCheckIn", value -> assertThat(value).isEqualTo(true));

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", ticketCode)))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.attendeeEmail", value -> assertThat(value).isEqualTo("ticket@example.com"))
                .hasPathSatisfying("$.checkedInAt", value -> assertThat(value).isNotEmpty())
                .hasPathSatisfying("$.firstCheckIn", value -> assertThat(value).isEqualTo(false));

        UUID cancelledAttendeeId = UUID.randomUUID();
        UUID cancelledRegistrationId = registerAndReadId(eventId, cancelledAttendeeId, "cancelled-ticket@example.com",
                "cancelled-ticket-key");
        String cancelledTicketResponse = assertThat(mvc.perform(get("/api/me/registrations/{registrationId}/ticket",
                cancelledRegistrationId)
                        .headers(attendeeHeaders(cancelledAttendeeId, "cancelled-ticket@example.com"))))
                .hasStatusOk()
                .actual().getResponse().getContentAsString();
        String cancelledTicketCode = objectMapper.readTree(cancelledTicketResponse).get("ticketCode").asText();

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", cancelledRegistrationId)
                        .headers(attendeeHeaders(cancelledAttendeeId, "cancelled-ticket@example.com"))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", cancelledTicketCode)))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Cancelled registrations cannot be checked in"));
    }

    @Test
    void ticketReadIsStableReadOnlyAndNotCached() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "stable-ticket@example.com", "stable-ticket");
        String hashBefore = registrationRepository.findById(registrationId).orElseThrow().getTicketCodeHash();

        String first = readTicketCode(registrationId, attendeeId, "stable-ticket@example.com");
        String second = readTicketCode(registrationId, attendeeId, "stable-ticket@example.com");

        assertThat(first).matches("[A-Z2-7]{16}").isEqualTo(second);
        assertThat(registrationRepository.findById(registrationId).orElseThrow().getTicketCodeHash())
                .isEqualTo(hashBefore)
                .isEqualTo(ticketCodes.hash(first));
    }

    @Test
    void concurrentScansOfOneTicketCheckInOnceAndWriteOneOutboxRow() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "double-scan@example.com", "double-scan");
        String ticketCode = readTicketCode(registrationId, attendeeId, "double-scan@example.com");

        List<Boolean> firstCheckIns = lockRaces().runWhileLocked(
                () -> jdbcTemplate.queryForList("select id from registrations where id = ? for update", registrationId),
                2,
                () -> ticketService.checkIn(organizerId, eventId, new CheckInRequestDTO(ticketCode)).firstCheckIn()
        );

        assertThat(firstCheckIns).containsExactlyInAnyOrder(true, false);
        assertThat(outboxRows(registrationId, "CheckInCompleted")).isEqualTo(1);
    }

    @Test
    void checkInQueuedBehindCancelIsRejected() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "scan-cancel@example.com", "scan-cancel");
        String ticketCode = readTicketCode(registrationId, attendeeId, "scan-cancel@example.com");

        // The test transaction plays a cancel that holds the event lock while the scan arrives.
        List<String> results = lockRaces().runWhileLocked(
                () -> {
                    lockEvent(eventId);
                    cancelRow(registrationId);
                },
                1,
                () -> {
                    try {
                        ticketService.checkIn(organizerId, eventId, new CheckInRequestDTO(ticketCode));
                        return "checked in";
                    } catch (ResponseStatusException ex) {
                        return ex.getStatusCode().value() + " " + ex.getReason();
                    }
                }
        );

        assertThat(results).containsExactly("409 Cancelled registrations cannot be checked in");
        assertThat(outboxRows(registrationId, "CheckInCompleted")).isZero();
    }

    @Test
    void cancelQueuedBehindCheckInIsRejected_CAP30() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "cancel-scan@example.com", "cancel-scan");

        // The test transaction plays a check-in that holds the event lock while the cancel arrives.
        List<String> results = lockRaces().runWhileLocked(
                () -> {
                    lockEvent(eventId);
                    checkInRow(registrationId);
                },
                1,
                () -> {
                    try {
                        registrationService.cancel(registrationId, attendeeId);
                        return "cancelled";
                    } catch (ResponseStatusException ex) {
                        return ex.getStatusCode().value() + " " + ex.getReason();
                    }
                }
        );

        assertThat(results).containsExactly("409 Checked-in registrations cannot be cancelled");
        assertThat(outboxRows(registrationId, "RegistrationCancelled")).isZero();
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void endedEventRejectsCheckIn_TIX13() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID earlyId = UUID.randomUUID();
        UUID lateId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        UUID early = registerAndReadId(eventId, earlyId, "ended-early@example.com", "ended-early");
        UUID late = registerAndReadId(eventId, lateId, "ended-late@example.com", "ended-late");
        String earlyCode = readTicketCode(early, earlyId, "ended-early@example.com");
        String lateCode = readTicketCode(late, lateId, "ended-late@example.com");
        assertThat(checkIn(organizerId, eventId, earlyCode)).hasStatusOk();
        endEvent(eventId);

        assertThat(checkIn(organizerId, eventId, lateCode))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Event has ended"));
        assertThat(checkIn(organizerId, eventId, earlyCode))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.firstCheckIn", value -> assertThat(value).isEqualTo(false));

        assertThat(registrationRepository.findById(late).orElseThrow().getCheckInStatus())
                .isEqualTo(CheckInStatus.NOT_CHECKED_IN);
        assertThat(outboxRows(late, "CheckInCompleted")).isZero();
        assertThat(outboxRows(early, "CheckInCompleted")).isEqualTo(1);
    }

    @Test
    void checkInNormalisesCode_TIX6() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "normalise@example.com", "normalise");
        String ticketCode = readTicketCode(registrationId, attendeeId, "normalise@example.com");
        String typedCode = "  " + ticketCode.toLowerCase(Locale.ROOT) + " ";

        assertThat(checkIn(organizerId, eventId, typedCode))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.registrationId", value -> assertThat(value).isEqualTo(registrationId.toString()))
                .hasPathSatisfying("$.firstCheckIn", value -> assertThat(value).isEqualTo(true));
    }

    @Test
    void unknownCodeIsNotFound_TIX7() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));

        assertThat(checkIn(organizerId, eventId, UNHELD_TICKET_CODE))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Registration not found for ticket code"));
    }

    @Test
    void codeFromAnotherEventIsNotFound_TIX7() throws Exception {
        UUID eventA = UUID.randomUUID();
        UUID eventB = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventA, organizerId, 5, 0, EventStatus.PUBLISHED));
        inventoryRepository.saveAndFlush(inventory(eventB, organizerId, 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventA, attendeeId, "other-event@example.com", "other-event");
        String ticketCode = readTicketCode(registrationId, attendeeId, "other-event@example.com");

        assertThat(checkIn(organizerId, eventB, ticketCode))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Registration not found for ticket code"));
        assertThat(registrationRepository.findById(registrationId).orElseThrow().getCheckInStatus())
                .isEqualTo(CheckInStatus.NOT_CHECKED_IN);
    }

    @Test
    void ticketHashIsWrittenWithTheRegistrationInsert_TIX2() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registerAndReadId(eventId, attendeeId, "hash@example.com", "hash-insert");

        String storedHash = jdbcTemplate.queryForObject("select ticket_code_hash from registrations where id = ?",
                String.class, registrationId);

        assertThat(storedHash).isEqualTo(ticketCodes.hash(readTicketCode(registrationId, attendeeId,
                "hash@example.com")));
    }

    @Test
    void ticketCodeHashIsUnique() {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        Registration first = registrationRepository.saveAndFlush(registration(eventId, UUID.randomUUID(), "hash-one"));
        Registration second = registrationRepository.saveAndFlush(registration(eventId, UUID.randomUUID(), "hash-two"));

        assertThatThrownBy(() -> jdbcTemplate.update("update registrations set ticket_code_hash = ? where id = ?",
                first.getTicketCodeHash(), second.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void checkInRow(UUID registrationId) {
        jdbcTemplate.update("update registrations set check_in_status = 'CHECKED_IN', checked_in_at = now() "
                + "where id = ?", registrationId);
    }

    private void cancelRow(UUID registrationId) {
        jdbcTemplate.update("update registrations set status = 'CANCELLED' where id = ?",
                registrationId);
    }
}
