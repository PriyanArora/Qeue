package io.github.priyanarora.qeue.registrationservice.web;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class PagedListIntegrationTests extends RegistrationIntegrationTest {
    private static final int MAX_PAGE_SIZE = 100;
    private static final String MY_REGISTRATIONS = "my registrations";
    private static final String ATTENDEES = "attendees";
    private static final String SURVEY_RESPONSES = "survey responses";

    /** One event with one registration and one survey response, so every list holds a row. */
    private record Fixture(UUID eventId, UUID organizerId, UUID attendeeId, String email, UUID surveyId) {
    }

    @ParameterizedTest
    @ValueSource(strings = {MY_REGISTRATIONS, ATTENDEES, SURVEY_RESPONSES})
    void listsArePagedWithCappedSize_CAP27(String list) throws Exception {
        Fixture fixture = fixture();

        assertThat(mvc.perform(listRequest(list, fixture).param("size", "500")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.page.size", value -> assertThat(value).isEqualTo(MAX_PAGE_SIZE))
                .hasPathSatisfying("$.page.number", value -> assertThat(value).isEqualTo(0))
                .hasPathSatisfying("$.page.totalElements", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$.page.totalPages", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$.content.length()", value -> assertThat(value).isEqualTo(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {MY_REGISTRATIONS, ATTENDEES, SURVEY_RESPONSES})
    void unknownSortParameterIsIgnored_CAP27(String list) throws Exception {
        Fixture fixture = fixture();

        assertThat(mvc.perform(listRequest(list, fixture).param("sort", "bogus,desc")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content.length()", value -> assertThat(value).isEqualTo(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {MY_REGISTRATIONS, ATTENDEES, SURVEY_RESPONSES})
    void pagePastTheLastReturnsEmptyContent_CAP27(String list) throws Exception {
        Fixture fixture = fixture();

        assertThat(mvc.perform(listRequest(list, fixture).param("page", "9999")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content.length()", value -> assertThat(value).isEqualTo(0))
                .hasPathSatisfying("$.page.totalElements", value -> assertThat(value).isEqualTo(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {MY_REGISTRATIONS, ATTENDEES, SURVEY_RESPONSES})
    void hugePageNumberReturnsEmptyContent_CAP27(String list) throws Exception {
        Fixture fixture = fixture();

        assertThat(mvc.perform(listRequest(list, fixture).param("page", "30000000").param("size", "100")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content.length()", value -> assertThat(value).isEqualTo(0))
                .hasPathSatisfying("$.page.totalElements", value -> assertThat(value).isEqualTo(1));
    }

    @Test
    void attendeeSearchFiltersBeforePagingAndMatchesLiterally_CAP27() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, UUID.randomUUID(), "axb@example.com", "wildcard-key");
        registerAndReadId(eventId, UUID.randomUUID(), "a_b@example.com", "literal-key");

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .param("query", "A_B")
                        .param("size", "1")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content[*].attendeeEmail",
                        value -> assertThat(value).asArray().containsExactly("a_b@example.com"))
                .hasPathSatisfying("$.page.totalElements", value -> assertThat(value).isEqualTo(1));
    }

    @Test
    void blankAttendeeQueryMatchesEveryAttendee_CAP27() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, UUID.randomUUID(), "first@example.com", "first-key");
        registerAndReadId(eventId, UUID.randomUUID(), "second@example.com", "second-key");

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .param("query", "   ")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.page.totalElements", value -> assertThat(value).isEqualTo(2));
    }

    private Fixture fixture() throws Exception {
        Fixture fixture = new Fixture(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID() + "@example.com", UUID.randomUUID());
        UUID questionId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(fixture.eventId(), fixture.organizerId(), 5, 0,
                EventStatus.PUBLISHED));
        eventInventoryConsumer.consumeEventMessage(surveyMessage(fixture.eventId(), fixture.surveyId(),
                List.of(surveyQuestion(questionId, false, "TEXT"))));
        registerAndReadId(fixture.eventId(), fixture.attendeeId(), fixture.email(), "paged-key");
        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", fixture.eventId(),
                        fixture.surveyId())
                        .headers(attendeeHeaders(fixture.attendeeId(), fixture.email()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", List.of(Map.of(
                                "questionId", questionId, "answerText", "Useful")))))))
                .hasStatus(HttpStatus.CREATED);
        return fixture;
    }

    private MockHttpServletRequestBuilder listRequest(String list, Fixture fixture) {
        HttpHeaders organizer = organizerHeaders(fixture.organizerId());
        return switch (list) {
            case MY_REGISTRATIONS -> get("/api/me/registrations")
                    .headers(attendeeHeaders(fixture.attendeeId(), fixture.email()));
            case ATTENDEES -> get("/api/organizer/events/{eventId}/registrations", fixture.eventId())
                    .headers(organizer);
            case SURVEY_RESPONSES -> get("/api/organizer/events/{eventId}/surveys/{surveyId}/responses",
                    fixture.eventId(), fixture.surveyId())
                    .headers(organizer);
            default -> throw new IllegalArgumentException("No list " + list);
        };
    }
}
