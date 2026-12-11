package io.github.priyanarora.qeue.identityservice.account;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;
import io.github.priyanarora.qeue.identityservice.LockRaces;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.node.ObjectNode;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@ExtendWith(OutputCaptureExtension.class)
class LoginLockoutIntegrationTests extends IdentityIntegrationTest {
    private static final String WRONG_PASSWORD = "WrongPassword1!";
    private static final int MAX_FAILURES = 10;
    private static final Duration FIFTEEN_MINUTES = Duration.ofMinutes(15);
    private static final Duration ONE_MILLI = Duration.ofMillis(1);

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void tenFailuresLockTheAccount_AUTH25() throws Exception {
        String email = signedUpEmail("lock");

        for (int attempt = 0; attempt < MAX_FAILURES; attempt++) {
            // Half the guesses in upper case, so the normalised email is the key
            String typed = attempt % 2 == 0 ? email : email.toUpperCase();
            assertThat(login(typed, WRONG_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void failuresOutsideWindowDoNotLock_AUTH25() throws Exception {
        String email = signedUpEmail("window");
        fail(email, MAX_FAILURES - 1);

        CLOCK.add(FIFTEEN_MINUTES);
        fail(email, 1);

        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void successfulLoginResetsFailures_AUTH25() throws Exception {
        String email = signedUpEmail("reset");
        fail(email, MAX_FAILURES - 1);
        assertThat(login(email, PASSWORD)).hasStatusOk();

        fail(email, MAX_FAILURES - 1);

        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void lockExpiresAfterFifteenMinutes_AUTH25() throws Exception {
        String email = signedUpEmail("expiry");
        fail(email, MAX_FAILURES);
        Instant tenthFailure = CLOCK.instant();

        // A guess during the lock must not extend it
        CLOCK.add(Duration.ofMinutes(5));
        fail(email, 1);

        CLOCK.setInstant(tenthFailure.plus(FIFTEEN_MINUTES).minus(ONE_MILLI));
        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);

        CLOCK.setInstant(tenthFailure.plus(FIFTEEN_MINUTES));
        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void concurrentFailuresAreAllCounted_AUTH25() throws Exception {
        String email = signedUpEmail("race");
        int sequential = 2;
        // The pool has 10 connections: one holds the lock, one polls, eight wait
        int concurrent = MAX_FAILURES - sequential;
        fail(email, sequential);
        LockRaces races = new LockRaces(transactionTemplate, jdbc);

        List<Integer> statuses = races.runWhileLocked(
                () -> jdbc.queryForList("select email from login_failures where email = ? for update", email),
                concurrent,
                () -> login(email, WRONG_PASSWORD).getResponse().getStatus());

        assertThat(statuses).containsOnly(HttpStatus.UNAUTHORIZED.value());
        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void expiredFailureRowsAreDeleted_AUTH25() {
        Instant now = CLOCK.instant();
        Instant windowPassed = now.minus(FIFTEEN_MINUTES);
        String bothPassed = randomEmail("purged");
        String lockActive = randomEmail("locked");
        String windowOpen = randomEmail("open");
        insertFailures(bothPassed, windowPassed, now);
        insertFailures(lockActive, windowPassed, now.plus(ONE_MILLI));
        insertFailures(windowOpen, now.minus(FIFTEEN_MINUTES).plus(ONE_MILLI), null);

        loginLockout.deleteExpired();

        assertThat(jdbc.queryForList("select email from login_failures where email in (?, ?, ?)", String.class,
                bothPassed, lockActive, windowOpen))
                .containsExactlyInAnyOrder(lockActive, windowOpen);
    }

    @Test
    void lockedAccountGivesSameResponseAsBadPassword_AUTH26() throws Exception {
        String email = signedUpEmail("same");
        String unknownEmail = randomEmail("unknown-same");
        String wrongPasswordBody = body(login(email, WRONG_PASSWORD));
        fail(email, MAX_FAILURES - 1);
        fail(unknownEmail, MAX_FAILURES);
        clearInvocations(passwordEncoder);

        String lockedBody = body(login(email, PASSWORD));
        String lockedUnknownBody = body(login(unknownEmail, PASSWORD));

        assertThat(lockedBody).isEqualTo(wrongPasswordBody).isEqualTo(lockedUnknownBody);
        // Each locked request still ran one BCrypt check
        verify(passwordEncoder, times(2)).matches(any(), anyString());
    }

    @Test
    void lockCheckRunsBeforeBcryptOnEveryGuess_AUTH26() throws Exception {
        String email = signedUpEmail("check");
        clearInvocations(passwordEncoder, loginLockout);

        fail(email, 1);

        InOrder order = inOrder(loginLockout, passwordEncoder);
        order.verify(loginLockout).isLocked(email);
        order.verify(passwordEncoder).matches(any(), anyString());
    }

    @Test
    void lockSetDuringBcryptStillRefusesLogin_AUTH26() throws Exception {
        String email = signedUpEmail("flip");
        Instant now = CLOCK.instant();
        // The lock lands after the first read and before BCrypt answers
        doAnswer(match -> {
            insertFailures(email, now, now.plus(FIFTEEN_MINUTES));
            return match.callRealMethod();
        }).when(passwordEncoder).matches(any(), anyString());

        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void lockoutLogCarriesUserIdNotEmail_OBS3(CapturedOutput output) throws Exception {
        String email = randomEmail("log");
        String unknownEmail = randomEmail("log-unknown");
        UUID userId = createVerifiedUser(email, "Log User", "ATTENDEE");

        fail(email, MAX_FAILURES);
        fail(unknownEmail, MAX_FAILURES);
        fail(email, 1);

        assertThat(output.getAll())
                .containsOnlyOnce("action=login_locked userId=" + userId)
                .contains("action=login_locked userId=none")
                .doesNotContainIgnoringCase(email)
                .doesNotContainIgnoringCase(unknownEmail)
                .doesNotContain(WRONG_PASSWORD);
    }

    private String signedUpEmail(String prefix) {
        String email = randomEmail(prefix);
        createVerifiedUser(email, "Lockout User", "ATTENDEE");
        return email;
    }

    private void fail(String email, int times) throws Exception {
        for (int attempt = 0; attempt < times; attempt++) {
            assertThat(login(email, WRONG_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }

    private MvcTestResult login(String email, String password) {
        return mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginRequest(email, password)));
    }

    /** The 401 body without the fields that differ per request. */
    private String body(MvcTestResult result) throws Exception {
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        ObjectNode problem = (ObjectNode) objectMapper.readTree(result.getResponse().getContentAsString());
        problem.remove(List.of("instance", "requestId"));
        return problem.toString();
    }

    private void insertFailures(String email, Instant windowStartedAt, Instant lockedUntil) {
        jdbc.update("insert into login_failures (email, failed_count, window_started_at, locked_until) "
                        + "values (?, ?, ?, ?)",
                email, MAX_FAILURES, utc(windowStartedAt), lockedUntil == null ? null : utc(lockedUntil));
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
