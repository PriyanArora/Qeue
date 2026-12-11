package io.github.priyanarora.qeue.eventservice.web;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class WebIntegrationTests extends EventIntegrationTest {
    @Test
    void organizerRouteWithoutUserHeadersIsUnauthorizedProblem() throws Exception {
        assertThat(mvc.perform(get("/api/organizer/events")))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo("Unauthorized"))
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo(401))
                .hasPathSatisfying("$.instance", value -> assertThat(value).isEqualTo("/api/organizer/events"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "organizer"})
    void unknownRoleHeaderIsUnauthorized_AUTH10(String role) throws Exception {
        assertThat(mvc.perform(get("/api/organizer/events")
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Email", "caller@example.com")
                        .header("X-User-Name", "Caller")
                        .header("X-User-Role", role)))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Sign-in is required"));
    }

    @Test
    void uncontractedPathFailsTheContractCheck_ERR8() {
        assertThat(mvc.get().uri("/api/not-in-contract"))
                .failure()
                .hasMessageContaining("No API path found");
    }

    @Test
    void malformedIdReturnsProblem_ERR8() throws Exception {
        assertThat(mvc.perform(get("/api/events/not-a-uuid")))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void wrongMethodReturnsProblem_ERR8() throws Exception {
        MvcTestResult result = mvc.perform(delete("/api/events"));

        assertThat(result)
                .hasStatus(HttpStatus.METHOD_NOT_ALLOWED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertMatchesDefaultProblem(result.getResponse());
    }

    @Test
    void lockWaitPastTimeoutGivesServiceUnavailable() throws Exception {
        UUID eventId = createDraftEvent("Busy " + UUID.randomUUID(), 20).id();

        int status = transactionTemplate.execute(tx -> {
            eventService.cancel(ORGANIZER_ID, eventId);
            return CompletableFuture.supplyAsync(() -> mvc.perform(
                                    post("/api/organizer/events/{eventId}/publish", eventId)
                                            .headers(organizerHeaders()))
                            .getResponse()
                            .getStatus())
                    .orTimeout(15, TimeUnit.SECONDS)
                    .join();
        });

        assertThat(status).isEqualTo(503);
    }
}
