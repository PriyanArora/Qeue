package io.github.priyanarora.qeue.identityservice.web;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;
import io.github.priyanarora.qeue.identityservice.user.User;
import io.github.priyanarora.qeue.identityservice.user.UserRepository;
import io.github.priyanarora.qeue.identityservice.user.UserRole;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class GlobalExceptionHandlerTests extends IdentityIntegrationTest {
    // SQL with another user's data, which a 500 body must never echo
    private static final String LEAKED_SQL = "select password_hash from users where email = 'other@example.com'";
    private static final String BUSY = "The service is busy. Try again shortly.";

    @Autowired
    private UserRepository users;

    @Autowired
    private HikariDataSource dataSource;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void unexpectedErrorIsGenericProblem_ERR4() {
        MvcTestResult result = throwing(() -> user(validEmail(), "Valid Row")).get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertThat(result).bodyText().doesNotContain(LEAKED_SQL).doesNotContain("Exception");
    }

    @Test
    void unexpectedErrorReturnsProblem_ERR8() {
        MvcTestResult result = throwing(() -> user(validEmail(), "Valid Row")).get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertMatchesDefaultProblem(result.getResponse());
    }

    static Stream<Named<Supplier<User>>> invalidUsers() {
        return Stream.of(
                Named.of("CHECK: mixed-case email",
                        () -> user("Mixed-" + UUID.randomUUID() + "@Example.com", "Invalid Row")),
                Named.of("NOT NULL: no display name", () -> user(validEmail(), null)));
    }

    private static User user(String email, String displayName) {
        return new User(email, "{bcrypt}hash", displayName, UserRole.ATTENDEE);
    }

    private static String validEmail() {
        return "valid-" + UUID.randomUUID() + "@example.com";
    }

    @ParameterizedTest
    @MethodSource("invalidUsers")
    void checkViolationIsServerErrorNotConflict_ERR3(Supplier<User> invalidUser) {
        assertThat(throwing(invalidUser).post().uri("/save-invalid").exchange())
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
    }

    @Test
    void poolExhaustionIsServiceUnavailable_ERR3() throws Exception {
        List<Connection> borrowed = new ArrayList<>();

        try {
            for (int i = 0; i < dataSource.getMaximumPoolSize(); i++) {
                borrowed.add(dataSource.getConnection());
            }

            assertThat(mvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginRequest(randomEmail("busy"), PASSWORD))))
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
    void statementTimeoutIsServiceUnavailable_ERR3() {
        MockMvcTester slow = MockMvcTester.of(List.of(new SlowController(transactionTemplate, entityManager)),
                builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());

        assertThat(slow.get().uri("/slow"))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo(BUSY);
    }

    private MockMvcTester throwing(Supplier<User> invalidUser) {
        return MockMvcTester.of(List.of(new ThrowingController(users, invalidUser)),
                builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());
    }

    @RestController
    static class ThrowingController {
        private final UserRepository users;
        private final Supplier<User> invalidUser;

        ThrowingController(UserRepository users, Supplier<User> invalidUser) {
            this.users = users;
            this.invalidUser = invalidUser;
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException(LEAKED_SQL);
        }

        @PostMapping("/save-invalid")
        void saveInvalid() {
            users.save(invalidUser.get());
        }
    }

    @RestController
    static class SlowController {
        private static final HibernateJpaDialect TRANSLATOR = new HibernateJpaDialect();
        private final TransactionTemplate transactions;
        private final EntityManager entityManager;

        SlowController(TransactionTemplate transactions, EntityManager entityManager) {
            this.transactions = transactions;
            this.entityManager = entityManager;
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
