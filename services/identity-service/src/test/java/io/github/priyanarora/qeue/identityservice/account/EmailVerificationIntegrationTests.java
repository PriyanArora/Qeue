package io.github.priyanarora.qeue.identityservice.account;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;
import io.github.priyanarora.qeue.identityservice.LockRaces;
import io.github.priyanarora.qeue.identityservice.outbox.IdentityOutboxMessage;
import io.github.priyanarora.qeue.identityservice.outbox.IdentityOutboxRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class EmailVerificationIntegrationTests extends IdentityIntegrationTest {
    private static final String WRONG_PASSWORD = "WrongPassword1!";
    private static final String VERIFICATION_ROUTING_KEY = "account.verification-requested.v1";
    private static final String UNVERIFIED_DETAIL = "Confirm your email before signing in.";
    private static final int MAX_FAILURES = 10;
    private static final String INSERT_USER = "insert into identity_users "
            + "(id, email, password_hash, display_name, role, created_at, updated_at) "
            + "values (?, ?, '{bcrypt}hash', 'Racing Row', 'ATTENDEE', now(), now())";

    @Autowired
    private IdentityOutboxRepository outboxRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void duplicateSignUpGetsSameNeutralAnswer_AUTH27() throws Exception {
        String email = randomEmail("neutral");
        clearInvocations(passwordEncoder);

        MvcTestResult first = signUp(email, "First Owner", "ATTENDEE");
        MvcTestResult second = signUp(email, "Someone Else", "ORGANIZER");

        assertThat(first).hasStatus(HttpStatus.ACCEPTED);
        assertThat(second).hasStatus(HttpStatus.ACCEPTED);
        assertThat(first.getResponse().getContentAsString()).isEmpty();
        assertThat(second.getResponse().getContentAsString()).isEmpty();
        // Both sign-ups hash the password, so both take about as long
        verify(passwordEncoder, times(2)).encode(any());
        UUID userId = userIdOf(email);
        assertThat(jdbcTemplate.queryForObject("select display_name from identity_users where id = ?",
                String.class, userId)).isEqualTo("First Owner");
        assertThat(tokenCount(userId)).isEqualTo(1);
        assertThat(outboxRowsFor(userId)).hasSize(1);
    }

    @Test
    void concurrentSignUpsWithOneEmailCreateOneAccount_AUTH27() {
        String email = randomEmail("race");
        LockRaces races = new LockRaces(transactionTemplate, jdbcTemplate);

        // The test's own insert holds the email, so both sign-ups wait on it and then find it taken
        List<Integer> statuses = races.runWhileLocked(
                () -> jdbcTemplate.update(INSERT_USER, UUID.randomUUID(), email),
                2,
                () -> signUp(email, "Racing User", "ATTENDEE").getResponse().getStatus());

        assertThat(statuses).containsOnly(HttpStatus.ACCEPTED.value());
        UUID userId = userIdOf(email);
        assertThat(jdbcTemplate.queryForObject("select count(*) from identity_users where email = ?",
                int.class, email)).isEqualTo(1);
        assertThat(tokenCount(userId)).isZero();
        assertThat(outboxRowsFor(userId)).isEmpty();
    }

    @Test
    void signUpWritesTheVerificationMessage_OUT14() {
        String email = randomEmail("message");
        String requestId = "req-" + UUID.randomUUID();

        assertThat(mvc.perform(post("/api/auth/register")
                        .header("X-Request-ID", requestId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email, "Message User", "ATTENDEE"))))
                .hasStatus(HttpStatus.ACCEPTED);

        UUID userId = userIdOf(email);
        IdentityOutboxMessage row = outboxRowsFor(userId).getFirst();
        assertThat(row.getEventType()).isEqualTo("AccountVerificationRequested");
        assertThat(row.getRoutingKey()).isEqualTo(VERIFICATION_ROUTING_KEY);
        assertThat(row.getRequestId()).isEqualTo(requestId);
        assertThat(row.getPayloadJson()).contains(email);
    }

    @Test
    void unverifiedAccountCannotLogIn_AUTH28() {
        String email = randomEmail("unverified");
        assertThat(signUp(email, "Unverified User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);

        assertThat(login(email, PASSWORD))
                .hasStatus(HttpStatus.FORBIDDEN)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(UNVERIFIED_DETAIL));
        assertThat(login(email, WRONG_PASSWORD))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Invalid email or password"));
    }

    @Test
    void lockedUnverifiedAccountGetsTheLockAnswer_AUTH28() {
        String email = randomEmail("locked-unverified");
        assertThat(signUp(email, "Locked User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);

        for (int attempt = 0; attempt < MAX_FAILURES; attempt++) {
            assertThat(login(email, WRONG_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private MvcTestResult login(String email, String password) {
        return mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginRequest(email, password)));
    }

    private UUID userIdOf(String email) {
        return jdbcTemplate.queryForObject("select id from identity_users where email = ?", UUID.class, email);
    }

    private int tokenCount(UUID userId) {
        return jdbcTemplate.queryForObject("select count(*) from account_tokens where user_id = ?", int.class, userId);
    }

    private List<IdentityOutboxMessage> outboxRowsFor(UUID userId) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getAggregateId().equals(userId))
                .toList();
    }
}
