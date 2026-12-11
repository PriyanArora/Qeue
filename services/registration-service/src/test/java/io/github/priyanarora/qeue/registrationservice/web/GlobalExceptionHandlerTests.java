package io.github.priyanarora.qeue.registrationservice.web;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTests extends RegistrationIntegrationTest {
    // SQL with another user's data, which a 500 body must never echo
    private static final String LEAKED_SQL = "select password_hash from users where email = 'other@example.com'";
    private static final HibernateJpaDialect TRANSLATOR = new HibernateJpaDialect();

    @Autowired
    private EntityManager entityManager;

    @Test
    void unexpectedErrorIsGenericProblem_ERR4() {
        MvcTestResult result = throwing(Map.of()).get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertThat(result).bodyText().doesNotContain(LEAKED_SQL).doesNotContain("Exception");
    }

    @Test
    void unexpectedErrorReturnsProblem_ERR8() {
        MvcTestResult result = throwing(Map.of()).get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertMatchesDefaultProblem(result.getResponse());
    }

    // The survey submission key is proven by the survey race test, since its repository is internal to that feature
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "idempotency | Idempotency key was already used for another event",
            "confirmed | Attendee is already registered for this event"
    })
    void everyNamedUniqueConstraintIsAConflict_ERR3(String violation, String detail) {
        UUID attendeeId = UUID.randomUUID();
        UUID eventId = savedInventory().getEventId();
        UUID otherEventId = savedInventory().getEventId();
        registrationRepository.saveAndFlush(registration(eventId, attendeeId, "first-key"));
        Map<String, Runnable> violations = Map.of(
                "idempotency", () -> registrationRepository.saveAndFlush(
                        registration(otherEventId, attendeeId, "first-key")),
                "confirmed", () -> registrationRepository.saveAndFlush(
                        registration(eventId, attendeeId, "second-key")));

        assertThat(throwing(violations).post().uri("/violate").param("violation", violation))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo(detail);
    }

    @ParameterizedTest
    @ValueSource(strings = {"check", "notNull"})
    void checkViolationIsServerErrorNotConflict_ERR3(String violation) {
        EventInventory zeroCapacity = inventory(UUID.randomUUID(), UUID.randomUUID(), 0, 0, EventStatus.PUBLISHED);
        EventInventory noVenue = inventory(UUID.randomUUID(), UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED);
        noVenue.setVenueName(null);
        Map<String, Runnable> violations = Map.of(
                "check", () -> inventoryRepository.saveAndFlush(zeroCapacity),
                "notNull", () -> inventoryRepository.saveAndFlush(noVenue));

        assertThat(throwing(violations).post().uri("/violate").param("violation", violation))
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
    }

    @Test
    void statementTimeoutIsServiceUnavailable_ERR3() {
        Map<String, Runnable> violations = Map.of("slow", this::sleepPastStatementTimeout);

        assertThat(throwing(violations).post().uri("/violate").param("violation", "slow"))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("The service is busy. Try again shortly.");
    }

    /** Sleeps past the pooled connection's statement_timeout, translated as a repository would. */
    private void sleepPastStatementTimeout() {
        try {
            transactionTemplate.executeWithoutResult(tx -> entityManager
                    .createNativeQuery("select pg_sleep(11)").getSingleResult());
        } catch (RuntimeException ex) {
            RuntimeException translated = TRANSLATOR.translateExceptionIfPossible(ex);
            throw translated == null ? ex : translated;
        }
    }

    private EventInventory savedInventory() {
        return inventoryRepository.saveAndFlush(inventory(UUID.randomUUID(), UUID.randomUUID(), 5, 0,
                EventStatus.PUBLISHED));
    }

    private static MockMvcTester throwing(Map<String, Runnable> violations) {
        return MockMvcTester.of(List.of(new ThrowingController(violations)),
                builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());
    }

    @RestController
    static class ThrowingController {
        private final Map<String, Runnable> violations;

        ThrowingController(Map<String, Runnable> violations) {
            this.violations = violations;
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException(LEAKED_SQL);
        }

        @PostMapping("/violate")
        void violate(@RequestParam String violation) {
            violations.get(violation).run();
        }
    }
}
