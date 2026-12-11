package io.github.priyanarora.qeue.eventservice.web;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTests extends EventIntegrationTest {
    // SQL with another user's data, which a 500 body must never echo
    private static final String LEAKED_SQL = "select password_hash from users where email = 'other@example.com'";
    @Autowired
    private EntityManager entityManager;

    @Test
    void unexpectedErrorIsGenericProblem_ERR4() {
        MvcTestResult result = throwing().get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertThat(result).bodyText().doesNotContain(LEAKED_SQL).doesNotContain("Exception");
    }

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

    @Test
    void statementTimeoutIsServiceUnavailable_ERR3() {
        assertThat(throwing().get().uri("/slow"))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("The service is busy. Try again shortly.");
    }

    private MockMvcTester throwing() {
        ThrowingController controller = new ThrowingController(jdbcTemplate, transactionTemplate, entityManager);
        return MockMvcTester.of(List.of(controller),
                builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());
    }

    @RestController
    static class ThrowingController {
        private static final HibernateJpaDialect TRANSLATOR = new HibernateJpaDialect();

        private final JdbcTemplate jdbc;

        private final TransactionTemplate transactions;

        private final EntityManager entityManager;

        ThrowingController(JdbcTemplate jdbc, TransactionTemplate transactions, EntityManager entityManager) {
            this.jdbc = jdbc;
            this.transactions = transactions;
            this.entityManager = entityManager;
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException(LEAKED_SQL);
        }

        @PostMapping("/break-event")
        void breakEvent(@RequestParam UUID eventId, @RequestParam String change) {
            jdbc.update("update events set " + change + " where id = ?", eventId);
        }

        /** Sleeps past the pooled connection's statement_timeout, translated as a repository would. */
        @GetMapping("/slow")
        void slow() {
            try {
                transactions.executeWithoutResult(tx -> entityManager
                        .createNativeQuery("select pg_sleep(11)").getSingleResult());
            } catch (RuntimeException ex) {
                RuntimeException translated = TRANSLATOR.translateExceptionIfPossible(ex);
                throw translated == null ? ex : translated;
            }
        }
    }
}
