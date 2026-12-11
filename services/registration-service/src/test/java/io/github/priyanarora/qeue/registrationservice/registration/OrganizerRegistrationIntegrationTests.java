package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class OrganizerRegistrationIntegrationTests extends RegistrationIntegrationTest {
    @Test
    void organizerCanFilterSortAndExportRegistrationAnswers() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        transactionTemplate.executeWithoutResult(status -> questionInventoryRepository.insertIfAbsent(questionId,
                eventId, false));

        assertThat(register(eventId, UUID.randomUUID(), "zulu@example.com", "zulu-key", List.of()))
                .hasStatus(HttpStatus.CREATED)
                .matches(MATCHES_CONTRACT);
        assertThat(register(eventId, UUID.randomUUID(), "alpha@example.com", "alpha-key", List.of(Map.of(
                "questionId", questionId,
                "answerText", "Vegetarian"
        )))).hasStatus(HttpStatus.CREATED).matches(MATCHES_CONTRACT);
        Registration cancelled = registration(eventId, UUID.randomUUID(), "cancelled-key");
        cancelled.setAttendeeEmail("beta@example.com");
        cancelled.setStatus(RegistrationStatus.CANCELLED);
        registrationRepository.saveAndFlush(cancelled);
        UUID typeId = UUID.randomUUID();
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "VIP", 5));
        Registration vip = registration(eventId, UUID.randomUUID(), "vip-key");
        vip.setAttendeeEmail("mike@example.com");
        vip.setRegistrationTypeId(typeId);
        registrationRepository.saveAndFlush(vip);

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("query", "example.com")
                        .queryParam("status", "CONFIRMED")
                        .queryParam("sort", "emailAsc")))
                .hasStatusOk()
                .matches(MATCHES_CONTRACT)
                .bodyJson()
                .hasPathSatisfying("$[*].attendeeEmail",
                        value -> assertThat(value).asArray().containsExactly("alpha@example.com", "mike@example.com",
                                "zulu@example.com"))
                .hasPathSatisfying("$[0].answers[0].answerText", value -> assertThat(value).isEqualTo("Vegetarian"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("registrationTypeId", typeId.toString())))
                .hasStatusOk()
                .matches(MATCHES_CONTRACT)
                .bodyJson()
                .hasPathSatisfying("$[*].attendeeEmail",
                        value -> assertThat(value).asArray().containsExactly("mike@example.com"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .matches(MATCHES_CONTRACT)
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
    void anotherOrganizerCannotReachTheEvent(HttpMethod method, String subPath) throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));

        assertThat(mvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId, UUID.randomUUID())
                        .headers(organizerHeaders(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ticketCode\":\"ANY-CODE\"}")))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Organizer does not own this event"));
    }

    @Test
    void csvExportNeutralisesFormulaCells() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, UUID.randomUUID(), "=HYPERLINK(1)@example.com", "formula-email");

        String csv = assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .actual().getResponse().getContentAsString();

        assertThat(csv).contains("\"'=HYPERLINK(1)@example.com\"").doesNotContain("\"=HYPERLINK");
    }
}
