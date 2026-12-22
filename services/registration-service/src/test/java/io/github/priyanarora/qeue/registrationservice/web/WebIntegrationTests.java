package io.github.priyanarora.qeue.registrationservice.web;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class WebIntegrationTests extends RegistrationIntegrationTest {
    @Autowired
    private HikariDataSource dataSource;

    @Test
    void rejectsRequestWithoutUserHeadersAsUnauthorized() throws Exception {
        assertThat(mvc.perform(get("/api/me/registrations")))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo(401))
                .hasPathSatisfying("$.instance", value -> assertThat(value).isEqualTo("/api/me/registrations"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "organizer"})
    void unknownRoleHeaderIsUnauthorized_AUTH10(String role) throws Exception {
        assertThat(mvc.perform(get("/api/me/registrations")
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
        assertThat(mvc.perform(get("/api/me/registrations/not-a-uuid/ticket")
                        .headers(attendeeHeaders(UUID.randomUUID(), "bad-id@example.com"))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void wrongMethodReturnsProblem_ERR8() throws Exception {
        MvcTestResult result = mvc.perform(put("/api/me/registrations")
                .headers(attendeeHeaders(UUID.randomUUID(), "bad-verb@example.com")));

        assertThat(result)
                .hasStatus(HttpStatus.METHOD_NOT_ALLOWED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertMatchesDefaultProblem(result.getResponse());
    }

    @Test
    void frameworkErrorsAreClientErrorsNotServerErrors() throws Exception {
        UUID organizerId = UUID.randomUUID();
        EventInventory inventory = inventoryRepository.saveAndFlush(inventory(UUID.randomUUID(), organizerId, 5, 0,
                EventStatus.PUBLISHED));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", inventory.getEventId())
                        .headers(organizerHeaders(organizerId))
                        .queryParam("status", "PENDING")))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void nulCharacterIsBadRequest_ERR3() throws Exception {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));

        assertBadRequest(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("query", "\u0000")),
                "Text contains a character that is not allowed");
    }

    @Test
    void lockWaitPastTimeoutGivesServiceUnavailable() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));

        try (var executor = Executors.newSingleThreadExecutor()) {
            int status = transactionTemplate.execute(tx -> {
                lockEvent(eventId);
                Future<Integer> attempt = executor.submit(() -> mvc.perform(post("/api/events/{eventId}/registrations",
                        eventId)
                                .headers(attendeeHeaders(UUID.randomUUID(), "lock-timeout@example.com"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(registrationRequest("lock-timeout"))).getResponse().getStatus());

                try {
                    return attempt.get(15, TimeUnit.SECONDS);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            assertThat(status).isEqualTo(503);
        }

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
    }

    @Test
    void poolExhaustionIsServiceUnavailable_ERR3() throws Exception {
        List<Connection> borrowed = new ArrayList<>();

        try {
            for (int i = 0; i < dataSource.getMaximumPoolSize(); i++) {
                borrowed.add(dataSource.getConnection());
            }

            assertThat(mvc.perform(get("/api/events/{eventId}/availability", UUID.randomUUID())))
                    .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                    .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .extractingPath("$.detail").isEqualTo("The service is busy. Try again shortly.");
        } finally {
            for (Connection connection : borrowed) {
                connection.close();
            }
        }
    }
}
