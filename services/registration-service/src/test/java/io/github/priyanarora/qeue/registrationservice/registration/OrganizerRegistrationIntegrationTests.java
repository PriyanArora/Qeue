package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class OrganizerRegistrationIntegrationTests extends RegistrationIntegrationTest {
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
    void organizerCanFilterSortAndExportRegistrationAnswers() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        transactionTemplate.executeWithoutResult(status -> questionInventoryRepository.insertIfAbsent(questionId,
                eventId, false));

        assertThat(register(eventId, UUID.randomUUID(), "zulu@example.com", "zulu-key", List.of()))
                .hasStatus(HttpStatus.CREATED);
        assertThat(register(eventId, UUID.randomUUID(), "alpha@example.com", "alpha-key", List.of(Map.of(
                "questionId", questionId,
                "answerText", "Vegetarian"
        )))).hasStatus(HttpStatus.CREATED);
        Registration cancelled = registration(eventId, attendee("beta@example.com"), "cancelled-key", Optional.empty());
        cancelled.cancel(Instant.now());
        registrationRepository.saveAndFlush(cancelled);
        UUID typeId = UUID.randomUUID();
        RegistrationTypeInventory vip = typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "VIP", 5));
        registrationRepository.saveAndFlush(
                registration(eventId, attendee("mike@example.com"), "vip-key", Optional.of(vip)));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("query", "example.com")
                        .queryParam("status", "CONFIRMED")
                        .queryParam("sort", "emailAsc")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[*].attendeeEmail",
                        value -> assertThat(value).asArray().containsExactly("alpha@example.com", "mike@example.com",
                                "zulu@example.com"))
                .hasPathSatisfying("$[0].answers[0].answerText", value -> assertThat(value).isEqualTo("Vegetarian"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("registrationTypeId", typeId.toString())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[*].attendeeEmail",
                        value -> assertThat(value).asArray().containsExactly("mike@example.com"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId))))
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

        String csv = assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .actual().getResponse().getContentAsString();

        assertThat(csv).contains("\"'=1+2@example.com\"").doesNotContain("\"=1+2");
    }

    private static Attendee attendee(String email) {
        return new Attendee(UUID.randomUUID(), email, email);
    }
}
