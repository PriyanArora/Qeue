package io.github.priyanarora.qeue.eventservice.event;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class EventPagingIntegrationTests extends EventIntegrationTest {
    private static final int MAX_PAGE_SIZE = 100;

    @ParameterizedTest
    @ValueSource(strings = {"/api/events", "/api/organizer/events"})
    void listsArePagedWithCappedSize_CAP27(String path) throws Exception {
        publish(createDraftEvent("Paged " + UUID.randomUUID(), 20).id());

        assertThat(mvc.perform(get(path).param("size", "500").headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.page.size", value -> assertThat(value).isEqualTo(MAX_PAGE_SIZE))
                .hasPathSatisfying("$.page.number", value -> assertThat(value).isEqualTo(0))
                .hasPathSatisfying("$.page.totalElements", value -> assertThat(value).asNumber().isNotNull())
                .hasPathSatisfying("$.page.totalPages", value -> assertThat(value).asNumber().isNotNull())
                .hasPathSatisfying("$.content.length()",
                        value -> assertThat(value).asNumber().satisfies(length -> assertThat(length.intValue())
                                .isBetween(1, MAX_PAGE_SIZE)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/events", "/api/organizer/events"})
    void unknownSortParameterIsIgnored_CAP27(String path) throws Exception {
        publish(createDraftEvent("Sorted " + UUID.randomUUID(), 20).id());
        String fixedOrder = mvc.perform(get(path).param("size", "100").headers(organizerHeaders()))
                .getResponse().getContentAsString();

        assertThat(mvc.perform(get(path).param("size", "100").param("sort", "bogus,desc")
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo(fixedOrder);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/events", "/api/organizer/events"})
    void pagePastTheLastReturnsEmptyContent_CAP27(String path) throws Exception {
        publish(createDraftEvent("Past the last " + UUID.randomUUID(), 20).id());

        assertThat(mvc.perform(get(path).param("page", "9999").headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content.length()", value -> assertThat(value).isEqualTo(0))
                .hasPathSatisfying("$.page.number", value -> assertThat(value).isEqualTo(9999))
                .hasPathSatisfying("$.page.totalElements",
                        value -> assertThat(value).asNumber().satisfies(total -> assertThat(total.intValue())
                                .isPositive()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/events", "/api/organizer/events"})
    void hugePageNumberReturnsEmptyContent_CAP27(String path) throws Exception {
        assertThat(mvc.perform(get(path).param("page", "30000000").param("size", "100").headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content.length()", value -> assertThat(value).isEqualTo(0));
    }

    @Test
    void tiedSortKeysNeverRepeatAcrossPages_CAP27() throws Exception {
        UUID organizerId = UUID.randomUUID();
        Instant startsAt = Instant.now().plusSeconds(86400);
        Instant endsAt = startsAt.plusSeconds(3600);

        for (int index = 0; index < 2; index++) {
            assertThat(mvc.perform(post("/api/organizer/events")
                            .headers(organizerHeaders(organizerId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(eventRequest("Tied " + index, 20, startsAt, endsAt))))
                    .hasStatus2xxSuccessful();
        }

        String first = firstOrganizerEventId(organizerId, 0);
        String second = firstOrganizerEventId(organizerId, 1);

        assertThat(first).isNotEqualTo(second);
    }

    private String firstOrganizerEventId(UUID organizerId, int page) throws Exception {
        String body = mvc.perform(get("/api/organizer/events")
                        .param("size", "1")
                        .param("page", String.valueOf(page))
                        .headers(organizerHeaders(organizerId)))
                .getResponse().getContentAsString();
        return objectMapper.readTree(body).get("content").get(0).get("id").asText();
    }
}
