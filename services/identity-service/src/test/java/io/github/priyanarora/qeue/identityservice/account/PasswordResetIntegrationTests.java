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

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class PasswordResetIntegrationTests extends IdentityIntegrationTest {
    private static final String RESET_MESSAGE = "PasswordResetRequested";
    private static final String VERIFY_MESSAGE = "AccountVerificationRequested";
    private static final String RESET_ROUTING_KEY = "account.password-reset-requested.v1";
    private static final String NEW_PASSWORD = "BrandNewPassword7!";
    private static final String WRONG_PASSWORD = "WrongPassword1!";
    private static final String INVALID_LINK = "This link is invalid or has expired.";
    private static final Duration RESET_LIFETIME = Duration.ofHours(1);
    private static final Duration VERIFY_LIFETIME = Duration.ofHours(24);
    private static final Duration CAP_WINDOW = Duration.ofHours(1);
    private static final Duration COOLDOWN = Duration.ofMinutes(5);
    private static final int HOURLY_CAP = 5;
    private static final int MAX_FAILURES = 10;

    @Autowired
    private IdentityOutboxRepository outboxRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void forgotPasswordAnswersAlikeForAnyEmail_AUTH32() throws Exception {
        String verified = randomEmail("forgot-verified");
        UUID verifiedId = createVerifiedUser(verified, "Verified User", "ATTENDEE");
        String unverified = randomEmail("forgot-unverified");
        assertThat(signUp(unverified, "Unverified User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        UUID unverifiedId = userIdOf(unverified);
        String locked = randomEmail("forgot-locked");
        UUID lockedId = createVerifiedUser(locked, "Locked User", "ATTENDEE");
        lock(locked);
        long rowsBefore = outboxRepository.count();
        clearInvocations(accountTokens);

        List<MvcTestResult> answers = List.of(forgot(randomEmail("forgot-unknown")), forgot(verified),
                forgot(unverified), forgot(locked));

        for (MvcTestResult answer : answers) {
            assertThat(answer).hasStatus(HttpStatus.ACCEPTED);
            assertThat(answer.getResponse().getContentAsString()).isEmpty();
        }

        assertThat(outboxRepository.count()).isEqualTo(rowsBefore + 2);
        assertThat(resetRows(verifiedId)).hasSize(1);
        assertThat(resetRows(unverifiedId)).isEmpty();
        assertThat(resetRows(lockedId)).hasSize(1);
        // Unknown and unverified emails mint and hash a token too, so every answer does the same token work
        verify(accountTokens, times(answers.size())).mint();
    }

    @Test
    void forgotWritesThePasswordResetMessage_OUT14() {
        String email = randomEmail("forgot-message");
        UUID userId = createVerifiedUser(email, "Message User", "ATTENDEE");
        String requestId = "req-" + UUID.randomUUID();

        assertThat(mvc.perform(post("/api/auth/password/forgot")
                        .header("X-Request-ID", requestId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email)))))
                .hasStatus(HttpStatus.ACCEPTED);

        IdentityOutboxMessage row = resetRows(userId).getFirst();
        assertThat(row.getRoutingKey()).isEqualTo(RESET_ROUTING_KEY);
        assertThat(row.getRequestId()).isEqualTo(requestId);
        assertThat(row.getPayloadJson()).contains(email);
    }

    @Test
    void forgotWithinCooldownSendsNoEmailAndFirstLinkWorks_AUTH31() {
        String email = randomEmail("forgot-cooldown");
        UUID userId = createVerifiedUser(email, "Cooldown User", "ATTENDEE");
        assertThat(forgot(email)).hasStatus(HttpStatus.ACCEPTED);
        String first = latestResetToken(userId);
        CLOCK.add(COOLDOWN.minusMillis(1));

        assertThat(forgot(email)).hasStatus(HttpStatus.ACCEPTED);

        assertThat(resetRows(userId)).hasSize(1);
        assertThat(reset(first, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void spentCapStillLeavesAWayToReset_AUTH31() {
        String email = randomEmail("forgot-cap");
        UUID userId = createVerifiedUser(email, "Cap User", "ATTENDEE");
        Instant start = CLOCK.instant();

        // Someone else asks as fast as the cooldown allows, and the purge runs in between
        for (int link = 0; link <= HOURLY_CAP; link++) {
            CLOCK.setInstant(start.plus(COOLDOWN.multipliedBy(link)));
            accountTokens.deleteExpired();
            assertThat(forgot(email)).hasStatus(HttpStatus.ACCEPTED);
        }

        assertThat(resetRows(userId)).hasSize(HOURLY_CAP);
        CLOCK.setInstant(start.plus(CAP_WINDOW).minusMillis(1));
        accountTokens.deleteExpired();
        assertThat(forgot(email)).hasStatus(HttpStatus.ACCEPTED);
        assertThat(resetRows(userId)).hasSize(HOURLY_CAP);

        CLOCK.setInstant(start.plus(CAP_WINDOW));
        assertThat(forgot(email)).hasStatus(HttpStatus.ACCEPTED);
        assertThat(resetRows(userId)).hasSize(HOURLY_CAP + 1);
        assertThat(reset(latestResetToken(userId), NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void concurrentResetWithOneTokenSucceedsOnce_AUTH33() {
        String email = randomEmail("reset-race");
        UUID userId = createVerifiedUser(email, "Racing User", "ATTENDEE");
        String token = requestReset(email, userId);
        LockRaces races = new LockRaces(transactionTemplate, jdbcTemplate);

        List<Integer> statuses = races.runWhileLocked(
                () -> jdbcTemplate.queryForList("select id from account_tokens where user_id = ? for update", userId),
                2,
                () -> reset(token, NEW_PASSWORD).getResponse().getStatus());

        assertThat(statuses).containsExactlyInAnyOrder(
                HttpStatus.NO_CONTENT.value(), HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void usedOrExpiredResetTokenIsRejectedAlike_AUTH33() throws Exception {
        String usedEmail = randomEmail("reset-used");
        String used = requestReset(usedEmail, createVerifiedUser(usedEmail, "Used User", "ATTENDEE"));
        assertThat(reset(used, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
        String expiredEmail = randomEmail("reset-expired");
        String expired = requestReset(expiredEmail, createVerifiedUser(expiredEmail, "Expired User", "ATTENDEE"));
        CLOCK.add(RESET_LIFETIME);

        String usedBody = body(reset(used, NEW_PASSWORD));

        assertThat(List.of(body(reset(expired, NEW_PASSWORD)), body(reset("unknown-token", NEW_PASSWORD))))
                .containsOnly(usedBody);
        assertThat(objectMapper.readTree(usedBody).get("detail").asText()).isEqualTo(INVALID_LINK);
        assertThat(login(expiredEmail, PASSWORD)).hasStatusOk();
    }

    @Test
    void resetTokenExpiresAtExactBoundary_AUTH33() {
        Instant issuedAt = CLOCK.instant();
        String inTimeEmail = randomEmail("reset-in-time");
        String justInTime = requestReset(inTimeEmail, createVerifiedUser(inTimeEmail, "In Time", "ATTENDEE"));
        String atExpiryEmail = randomEmail("reset-at-expiry");
        String atExpiry = requestReset(atExpiryEmail, createVerifiedUser(atExpiryEmail, "At Expiry", "ATTENDEE"));

        CLOCK.setInstant(issuedAt.plus(RESET_LIFETIME).minusMillis(1));
        assertThat(reset(justInTime, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        CLOCK.setInstant(issuedAt.plus(RESET_LIFETIME));
        assertThat(reset(atExpiry, NEW_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void newResetRequestInvalidatesOlderTokens_AUTH33() {
        String email = randomEmail("reset-newer");
        UUID userId = createVerifiedUser(email, "Newer User", "ATTENDEE");
        String older = requestReset(email, userId);
        CLOCK.add(COOLDOWN);

        String newer = requestReset(email, userId);

        assertThat(newer).isNotEqualTo(older);
        assertThat(reset(older, NEW_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(reset(newer, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void verifyTokenCannotResetAPassword_AUTH33() {
        String email = randomEmail("reset-verify-token");
        assertThat(signUp(email, "Unverified User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        String verifyToken = latestToken(userIdOf(email), VERIFY_MESSAGE);

        assertThat(reset(verifyToken, NEW_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(INVALID_LINK));
        assertThat(login(email, NEW_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void weakPasswordAtResetKeepsTheLink_AUTH34() {
        String email = randomEmail("reset-weak");
        String token = requestReset(email, createVerifiedUser(email, "Weak User", "ATTENDEE"));

        assertThat(reset(token, "short")).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.password",
                        value -> assertThat(value).isEqualTo("Password must be between 15 and 64 characters"));
        assertThat(reset(token, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(login(email, NEW_PASSWORD)).hasStatusOk();
    }

    @Test
    void resetUnlocksLockedAccount_AUTH34() {
        String email = randomEmail("reset-locked");
        UUID userId = createVerifiedUser(email, "Locked User", "ATTENDEE");
        lock(email);
        String token = requestReset(email, userId);

        assertThat(reset(token, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(login(email, NEW_PASSWORD)).hasStatusOk();
        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void unverifiedAccountGetsNoResetLinkAndItsOwnerSignsUpAgain_AUTH32() {
        String email = randomEmail("reset-unverified");
        assertThat(signUp(email, "Someone Else", "ORGANIZER")).hasStatus(HttpStatus.ACCEPTED);
        UUID userId = userIdOf(email);
        CLOCK.add(COOLDOWN);

        assertThat(forgot(email)).hasStatus(HttpStatus.ACCEPTED);
        assertThat(resetRows(userId)).isEmpty();

        assertThat(signUp(email, "Inbox Owner", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(mvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("token", latestToken(userId, VERIFY_MESSAGE), "password", PASSWORD)))))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(login(email, PASSWORD)).hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.displayName", value -> assertThat(value).isEqualTo("Inbox Owner"))
                .hasPathSatisfying("$.role", value -> assertThat(value).isEqualTo("ATTENDEE"));
    }

    @Test
    void resetVoidsEveryOutstandingLink_AUTH37() {
        String email = randomEmail("reset-voids");
        assertThat(signUp(email, "Unverified User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        UUID userId = userIdOf(email);
        String verifyLink = latestToken(userId, VERIFY_MESSAGE);
        // Only a verified account gets a reset link
        jdbcTemplate.update("update identity_users set email_verified_at = now() where id = ?", userId);
        String resetLink = requestReset(email, userId);

        assertThat(reset(resetLink, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(mvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("token", verifyLink, "password", NEW_PASSWORD)))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        // The void keeps the counters, so the cooldown still holds
        assertThat(forgot(email)).hasStatus(HttpStatus.ACCEPTED);
        assertThat(resetRows(userId)).hasSize(1);
    }

    @Test
    void expiredAccountTokensAreDeleted_AUTH36() {
        Instant start = CLOCK.instant();
        String resetEmail = randomEmail("purge-reset");
        UUID resetUser = createVerifiedUser(resetEmail, "Reset User", "ATTENDEE");
        requestReset(resetEmail, resetUser);
        String verifyEmail = randomEmail("purge-verify");
        assertThat(signUp(verifyEmail, "Verify User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        UUID verifyUser = userIdOf(verifyEmail);
        CLOCK.setInstant(start.plusSeconds(1));
        String liveEmail = randomEmail("purge-live");
        assertThat(signUp(liveEmail, "Live User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        UUID liveUser = userIdOf(liveEmail);

        CLOCK.setInstant(start.plus(RESET_LIFETIME).minusMillis(1));
        accountTokens.deleteExpired();
        assertThat(tokenCount(resetUser)).isEqualTo(1);

        // The reset token and its cap window end together, and the verify token outlives its window
        CLOCK.setInstant(start.plus(RESET_LIFETIME));
        accountTokens.deleteExpired();
        assertThat(tokenCount(resetUser)).isZero();
        assertThat(tokenCount(verifyUser)).isEqualTo(1);

        CLOCK.setInstant(start.plus(VERIFY_LIFETIME));
        accountTokens.deleteExpired();
        assertThat(tokenCount(verifyUser)).isZero();
        assertThat(tokenCount(liveUser)).isEqualTo(1);
    }

    private void lock(String email) {
        for (int attempt = 0; attempt < MAX_FAILURES; attempt++) {
            assertThat(login(email, WRONG_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private String requestReset(String email, UUID userId) {
        assertThat(forgot(email)).hasStatus(HttpStatus.ACCEPTED);
        return latestResetToken(userId);
    }

    private String latestResetToken(UUID userId) {
        return latestToken(userId, RESET_MESSAGE);
    }

    // The raw token as the newest outbox message of that type carries it
    private String latestToken(UUID userId, String eventType) {
        String payload = rowsFor(userId, eventType).stream()
                .max(Comparator.comparing(IdentityOutboxMessage::getSeq))
                .orElseThrow()
                .getPayloadJson();
        return objectMapper.readTree(payload).get("token").asText();
    }

    private List<IdentityOutboxMessage> resetRows(UUID userId) {
        return rowsFor(userId, RESET_MESSAGE);
    }

    private List<IdentityOutboxMessage> rowsFor(UUID userId, String eventType) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getAggregateId().equals(userId) && row.getEventType().equals(eventType))
                .toList();
    }

    private MvcTestResult forgot(String email) {
        return mvc.perform(post("/api/auth/password/forgot")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email))));
    }

    private MvcTestResult reset(String token, String password) {
        return mvc.perform(post("/api/auth/password/reset")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token, "password", password))));
    }

    private MvcTestResult login(String email, String password) {
        return mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginRequest(email, password)));
    }

    private static String body(MvcTestResult result) throws Exception {
        return result.getResponse().getContentAsString();
    }

    private UUID userIdOf(String email) {
        return jdbcTemplate.queryForObject("select id from identity_users where email = ?", UUID.class, email);
    }

    private int tokenCount(UUID userId) {
        return jdbcTemplate.queryForObject("select count(*) from account_tokens where user_id = ?", int.class, userId);
    }
}
