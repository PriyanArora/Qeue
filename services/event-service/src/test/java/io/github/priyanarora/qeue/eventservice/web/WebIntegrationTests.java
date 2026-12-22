package io.github.priyanarora.qeue.eventservice.web;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@ExtendWith(OutputCaptureExtension.class)
class WebIntegrationTests extends EventIntegrationTest {
    private static final String BUSY = "The service is busy. Try again shortly.";

    @Autowired
    private HikariDataSource dataSource;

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
    void nulCharacterIsBadRequest_ERR3() throws Exception {
        Map<String, Object> body = new HashMap<>(objectMapper.readValue(eventRequest("Nul Event", 10), Map.class));
        body.put("description", "Before\u0000after");

        assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Text contains a character that is not allowed");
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

    @Test
    void poolExhaustionIsServiceUnavailable_ERR3() throws Exception {
        List<Connection> borrowed = new ArrayList<>();

        try {
            for (int i = 0; i < dataSource.getMaximumPoolSize(); i++) {
                borrowed.add(dataSource.getConnection());
            }

            assertThat(mvc.perform(get("/api/events/{eventId}", UUID.randomUUID())))
                    .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                    .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .extractingPath("$.detail").isEqualTo(BUSY);
        } finally {
            for (Connection connection : borrowed) {
                connection.close();
            }
        }
    }

    @Test
    void transientFailureIsLoggedAsWarning_ERR3(CapturedOutput output) throws Exception {
        UUID eventId = UUID.randomUUID();
        List<Connection> borrowed = new ArrayList<>();

        try {
            for (int i = 0; i < dataSource.getMaximumPoolSize(); i++) {
                borrowed.add(dataSource.getConnection());
            }

            assertThat(mvc.perform(get("/api/events/{eventId}", eventId)))
                    .hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        } finally {
            for (Connection connection : borrowed) {
                connection.close();
            }
        }

        assertThat(output.getAll().lines().filter(line -> line.contains("action=transient_failure")))
                .singleElement()
                .satisfies(line -> assertThat(line)
                        .contains("\"level\":\"WARN\"")
                        .contains("method=GET path=/api/events/" + eventId));
    }
}
