package io.github.priyanarora.qeue.eventservice.web;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTests extends EventIntegrationTest {
    @Test
    void unexpectedErrorReturnsProblem_ERR8() {
        MvcTestResult result = throwing().get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertMatchesDefaultProblem(result.getResponse());
    }

    @ParameterizedTest
    @ValueSource(strings = {"capacity = 0", "title = null"})
    void checkViolationIsServerErrorNotConflict_ERR3(String change) throws Exception {
        UUID eventId = createDraftEvent("Broken Row " + UUID.randomUUID(), 20).id();

        assertThat(throwing().post().uri("/break-event").param("eventId", eventId.toString())
                        .param("change", change))
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
    }

    private MockMvcTester throwing() {
        return MockMvcTester.of(List.of(new ThrowingController(jdbcTemplate)),
                builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());
    }

    @RestController
    static class ThrowingController {
        private final JdbcTemplate jdbc;

        ThrowingController(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("boom");
        }

        @PostMapping("/break-event")
        void breakEvent(@RequestParam UUID eventId, @RequestParam String change) {
            jdbc.update("update events set " + change + " where id = ?", eventId);
        }
    }
}
