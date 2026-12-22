package io.github.priyanarora.qeue.identityservice.account;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;
import io.github.priyanarora.qeue.identityservice.LockRaces;
import io.github.priyanarora.qeue.identityservice.outbox.IdentityOutboxMessage;
import io.github.priyanarora.qeue.identityservice.outbox.IdentityOutboxPublisher;
import io.github.priyanarora.qeue.identityservice.outbox.IdentityOutboxRepository;
import io.github.priyanarora.qeue.identityservice.outbox.OutboxStatus;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class EmailVerificationIntegrationTests extends IdentityIntegrationTest {
    private static final String WRONG_PASSWORD = "WrongPassword1!";
    private static final String VERIFICATION_ROUTING_KEY = "account.verification-requested.v1";
    private static final String LOGIN_REFUSED =
            "Invalid email or password, or the email is not confirmed yet";
    private static final String INVALID_LINK = "This link is invalid or has expired.";
    private static final Duration TOKEN_LIFETIME = Duration.ofHours(24);
    private static final Duration CAP_WINDOW = Duration.ofHours(1);
    private static final Duration COOLDOWN = Duration.ofMinutes(5);
    private static final int HOURLY_CAP = 5;
    private static final String OTHER_PASSWORD = "AnotherPassword9!";
    private static final int MAX_FAILURES = 10;
    private static final Duration LOCK = Duration.ofMinutes(15);
    private static final String WRONG_PASSWORD_DETAIL = "Wrong password.";
    private static final String INSERT_USER = "insert into identity_users "
            + "(id, email, password_hash, display_name, role, created_at, updated_at) "
            + "values (?, ?, '{bcrypt}hash', 'Racing Row', 'ATTENDEE', now(), now())";

    @Autowired
    private IdentityOutboxRepository outboxRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private IdentityOutboxPublisher outboxPublisher;

    @Test
    void duplicateSignUpGetsSameNeutralAnswer_AUTH27() throws Exception {
        String taken = randomEmail("neutral-taken");
        UUID takenId = createVerifiedUser(taken, "First Owner", "ATTENDEE");
        clearInvocations(passwordEncoder, accountTokens);

        MvcTestResult fresh = signUp(randomEmail("neutral-new"), "New Owner", "ATTENDEE");
        MvcTestResult duplicate = signUpWith(taken, OTHER_PASSWORD, "Someone Else", "ORGANIZER");

        assertThat(fresh).hasStatus(HttpStatus.ACCEPTED);
        assertThat(duplicate).hasStatus(HttpStatus.ACCEPTED);
        assertThat(fresh.getResponse().getContentAsString()).isEmpty();
        assertThat(duplicate.getResponse().getContentAsString()).isEmpty();
        // Both sign-ups hash the password, so both take about as long
        verify(passwordEncoder, times(2)).encode(any());
        verify(accountTokens, times(2)).mint();
        // A verified account is never changed by sign-up
        assertThat(displayNameOf(takenId)).isEqualTo("First Owner");
        assertThat(login(taken, OTHER_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(login(taken, PASSWORD)).hasStatusOk();
        assertThat(tokenCount(takenId)).isZero();
        assertThat(outboxRowsFor(takenId)).isEmpty();
    }

    @Test
    void signUpForUnverifiedEmailHandsItToTheLatestSignUp_AUTH27() {
        String email = randomEmail("prehijack");
        assertThat(signUpWith(email, OTHER_PASSWORD, "Attacker", "ORGANIZER")).hasStatus(HttpStatus.ACCEPTED);
        UUID userId = userIdOf(email);
        String attackerLink = latestToken(userId);
        CLOCK.add(COOLDOWN);

        assertThat(signUp(email, "Victim", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        String victimLink = latestToken(userId);

        assertThat(confirm(attackerLink, OTHER_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(confirm(victimLink)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(login(email, OTHER_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(login(email, PASSWORD)).hasStatusOk();
        assertThat(displayNameOf(userId)).isEqualTo("Victim");
        assertThat(jdbcTemplate.queryForObject("select role from identity_users where id = ?", String.class, userId))
                .isEqualTo("ATTENDEE");
    }

    @Test
    void concurrentSignUpsWithOneEmailCreateOneAccount_AUTH27() {
        String email = randomEmail("race");
        LockRaces races = new LockRaces(transactionTemplate, jdbcTemplate);

        // The test's own unverified insert holds the email, so both sign-ups wait on it and then replace it
        List<Integer> statuses = races.runWhileLocked(
                () -> jdbcTemplate.update(INSERT_USER, UUID.randomUUID(), email),
                2,
                () -> signUp(email, "Racing User", "ATTENDEE").getResponse().getStatus());

        assertThat(statuses).containsOnly(HttpStatus.ACCEPTED.value());
        UUID userId = userIdOf(email);
        assertThat(jdbcTemplate.queryForObject("select count(*) from identity_users where email = ?",
                int.class, email)).isEqualTo(1);
        // The cooldown lets only one of the two send a link
        assertThat(tokenCount(userId)).isEqualTo(1);
        assertThat(outboxRowsFor(userId)).hasSize(1);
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
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(LOGIN_REFUSED));
        assertThat(login(email, WRONG_PASSWORD))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(LOGIN_REFUSED));
    }

    @Test
    void signUpThenLoginHidesWhichEmailsAreVerified_AUTH28() throws Exception {
        String verified = randomEmail("probe-verified");
        createVerifiedUser(verified, "Real Owner", "ATTENDEE");
        String fresh = randomEmail("probe-new");
        assertThat(signUpWith(verified, OTHER_PASSWORD, "Prober", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(signUpWith(fresh, OTHER_PASSWORD, "Prober", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        clearInvocations(passwordEncoder);

        String verifiedAnswer = refusal(login(verified, OTHER_PASSWORD));
        String freshAnswer = refusal(login(fresh, OTHER_PASSWORD));

        assertThat(freshAnswer).isEqualTo(verifiedAnswer);
        // Each login ran one BCrypt check, so both take about as long
        verify(passwordEncoder, times(2)).matches(any(), anyString());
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

    @Test
    void verificationTokenWorksOnceAndIsStoredHashed_AUTH29() throws Exception {
        String email = randomEmail("verify");
        UUID userId = signUpUnverified(email);
        String token = latestToken(userId);

        assertThat(jdbcTemplate.queryForObject("select token_hash from account_tokens where user_id = ?",
                String.class, userId)).isEqualTo(sha256Hex(token));
        assertThat(rowText("account_tokens", "user_id", userId)).doesNotContain(token);
        assertThat(confirm(token)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(confirm(token)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(INVALID_LINK));
        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void tokenExpiresAtExactBoundary_AUTH29() {
        Instant issuedAt = CLOCK.instant();
        String justInTime = latestToken(signUpUnverified(randomEmail("in-time")));
        String atExpiry = latestToken(signUpUnverified(randomEmail("at-expiry")));

        CLOCK.setInstant(issuedAt.plus(TOKEN_LIFETIME).minusMillis(1));
        assertThat(confirm(justInTime)).hasStatus(HttpStatus.NO_CONTENT);

        CLOCK.setInstant(issuedAt.plus(TOKEN_LIFETIME));
        assertThat(confirm(atExpiry)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void usedExpiredOrUnknownTokenGetSameAnswer_AUTH29() throws Exception {
        String used = latestToken(signUpUnverified(randomEmail("used")));
        assertThat(confirm(used)).hasStatus(HttpStatus.NO_CONTENT);
        String expired = latestToken(signUpUnverified(randomEmail("expired")));
        CLOCK.setInstant(CLOCK.instant().plus(TOKEN_LIFETIME));

        String usedBody = body(confirm(used));

        assertThat(List.of(body(confirm(expired)), body(confirm("unknown-token")), body(confirm("not base64 !"))))
                .containsOnly(usedBody);
        assertThat(objectMapper.readTree(usedBody).get("detail").asText()).isEqualTo(INVALID_LINK);
    }

    @Test
    void concurrentVerifiesWithOneTokenSucceedOnce_AUTH29() {
        UUID userId = signUpUnverified(randomEmail("verify-race"));
        String token = latestToken(userId);
        LockRaces races = new LockRaces(transactionTemplate, jdbcTemplate);

        List<Integer> statuses = races.runWhileLocked(
                () -> jdbcTemplate.queryForList("select id from account_tokens where user_id = ? for update", userId),
                2,
                () -> confirm(token).getResponse().getStatus());

        assertThat(statuses).containsExactlyInAnyOrder(
                HttpStatus.NO_CONTENT.value(), HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void publishedAccountTokenRowKeepsNoToken_AUTH29() {
        UUID userId = signUpUnverified(randomEmail("published"));
        String token = latestToken(userId);
        doAnswer(send -> {
            CorrelationData correlation = send.getArgument(4);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));

        outboxPublisher.publishPending();

        IdentityOutboxMessage row = outboxRowsFor(userId).getFirst();
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(row.getPayloadJson()).isNull();
        assertThat(rowText("identity_outbox_messages", "aggregate_id", userId)).doesNotContain(token);
    }

    @Test
    void resendInvalidatesOlderTokens_AUTH30() {
        String email = randomEmail("resend");
        UUID userId = signUpUnverified(email);
        String older = latestToken(userId);
        CLOCK.add(COOLDOWN);

        assertThat(resend(email)).hasStatus(HttpStatus.ACCEPTED);
        String newer = latestToken(userId);

        assertThat(newer).isNotEqualTo(older);
        assertThat(confirm(older)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(confirm(newer)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void resendAnswersTheSameForAnyEmail_AUTH30() throws Exception {
        String unverified = randomEmail("resend-unverified");
        UUID unverifiedId = signUpUnverified(unverified);
        String verified = randomEmail("resend-verified");
        UUID verifiedId = createVerifiedUser(verified, "Verified User", "ATTENDEE");
        CLOCK.add(COOLDOWN);
        long rowsBefore = outboxRepository.count();
        clearInvocations(accountTokens);

        MvcTestResult unknownAnswer = resend(randomEmail("resend-unknown"));
        MvcTestResult verifiedAnswer = resend(verified);
        MvcTestResult unverifiedAnswer = resend(unverified);

        for (MvcTestResult answer : List.of(unknownAnswer, verifiedAnswer, unverifiedAnswer)) {
            assertThat(answer).hasStatus(HttpStatus.ACCEPTED);
            assertThat(answer.getResponse().getContentAsString()).isEmpty();
        }

        assertThat(outboxRepository.count()).isEqualTo(rowsBefore + 1);
        assertThat(outboxRowsFor(unverifiedId)).hasSize(2);
        assertThat(outboxRowsFor(verifiedId)).isEmpty();
        // Unknown and verified emails mint and hash a token too, so every answer does the same token work
        verify(accountTokens, times(3)).mint();
    }

    @Test
    void resendWithinCooldownSendsNoEmailAndFirstLinkWorks_AUTH31() {
        String email = randomEmail("cooldown");
        UUID userId = signUpUnverified(email);
        String first = latestToken(userId);
        CLOCK.add(COOLDOWN.minusMillis(1));

        assertThat(resend(email)).hasStatus(HttpStatus.ACCEPTED);
        assertThat(resend(email)).hasStatus(HttpStatus.ACCEPTED);

        assertThat(outboxRowsFor(userId)).hasSize(1);
        assertThat(confirm(first)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void hourlyCapStopsNewLinks_AUTH31() {
        String email = randomEmail("cap");
        Instant start = CLOCK.instant();
        UUID userId = signUpUnverified(email);

        // Each resend lands exactly as the cooldown ends, until the cap is reached
        for (int link = 1; link <= HOURLY_CAP; link++) {
            CLOCK.setInstant(start.plus(COOLDOWN.multipliedBy(link)));
            assertThat(resend(email)).hasStatus(HttpStatus.ACCEPTED);
        }

        assertThat(outboxRowsFor(userId)).hasSize(HOURLY_CAP);
        CLOCK.setInstant(start.plus(CAP_WINDOW).minusMillis(1));
        assertThat(resend(email)).hasStatus(HttpStatus.ACCEPTED);
        assertThat(outboxRowsFor(userId)).hasSize(HOURLY_CAP);

        CLOCK.setInstant(start.plus(CAP_WINDOW));
        assertThat(resend(email)).hasStatus(HttpStatus.ACCEPTED);
        assertThat(outboxRowsFor(userId)).hasSize(HOURLY_CAP + 1);
        assertThat(confirm(latestToken(userId))).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void ownerCanSignUpAnHourAfterSomeoneSpentTheCap_AUTH31() {
        String email = randomEmail("cap-sign-up");
        Instant start = CLOCK.instant();

        for (int link = 0; link < HOURLY_CAP; link++) {
            CLOCK.setInstant(start.plus(COOLDOWN.multipliedBy(link)));
            assertThat(signUpWith(email, OTHER_PASSWORD, "Attacker", "ORGANIZER")).hasStatus(HttpStatus.ACCEPTED);
        }

        UUID userId = userIdOf(email);
        assertThat(outboxRowsFor(userId)).hasSize(HOURLY_CAP);
        CLOCK.setInstant(start.plus(CAP_WINDOW));
        assertThat(signUp(email, "Inbox Owner", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);

        assertThat(outboxRowsFor(userId)).hasSize(HOURLY_CAP + 1);
        assertThat(confirm(latestToken(userId))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void attackerThenVictimSignUpOnlyVictimVerifies_AUTH37() {
        String email = randomEmail("attacker-first");
        assertThat(signUpWith(email, OTHER_PASSWORD, "Attacker", "ORGANIZER")).hasStatus(HttpStatus.ACCEPTED);
        UUID userId = userIdOf(email);
        String attackerLink = latestToken(userId);
        CLOCK.add(COOLDOWN);
        assertThat(signUp(email, "Victim", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        String victimLink = latestToken(userId);

        assertThat(confirm(attackerLink, OTHER_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(INVALID_LINK));
        assertThat(confirm(victimLink, OTHER_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(WRONG_PASSWORD_DETAIL));
        assertThat(confirm(victimLink)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void victimThenAttackerSignUpOnlyTheRightPasswordVerifies_AUTH37() {
        String email = randomEmail("victim-first");
        UUID userId = signUpUnverified(email);
        String victimLink = latestToken(userId);
        CLOCK.add(COOLDOWN);
        assertThat(signUpWith(email, OTHER_PASSWORD, "Attacker", "ORGANIZER")).hasStatus(HttpStatus.ACCEPTED);
        String linkInVictimsInbox = latestToken(userId);

        assertThat(confirm(victimLink)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(INVALID_LINK));
        assertThat(confirm(linkInVictimsInbox)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(WRONG_PASSWORD_DETAIL));
        // The inbox owner signs up again and verifies with their own password
        CLOCK.add(COOLDOWN);
        assertThat(signUp(email, "Victim", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(confirm(linkInVictimsInbox, OTHER_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(confirm(latestToken(userId))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(login(email, OTHER_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void verifyWithWrongPasswordKeepsTheLinkAndCountsAGuess_AUTH37() {
        String email = randomEmail("verify-wrong");
        String link = latestToken(signUpUnverified(email));

        assertThat(confirm(link, WRONG_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(WRONG_PASSWORD_DETAIL));
        assertThat(failedCount(email)).isEqualTo(1);
        assertThat(confirm(link)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(failedCount(email)).isZero();
    }

    @Test
    void lockedAccountCannotVerifyWithTheRightPassword_AUTH37() {
        String email = randomEmail("verify-locked");
        String link = latestToken(signUpUnverified(email));

        for (int attempt = 0; attempt < MAX_FAILURES; attempt++) {
            assertThat(login(email, WRONG_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        assertThat(confirm(link)).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(WRONG_PASSWORD_DETAIL));
        CLOCK.add(LOCK);
        assertThat(confirm(link)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void signUpInsideTheCooldownVoidsTheOlderLink_AUTH37() {
        String email = randomEmail("cooldown-void");
        Instant start = CLOCK.instant();
        UUID userId = signUpUnverified(email);
        String first = latestToken(userId);

        CLOCK.setInstant(start.plus(COOLDOWN).minusMillis(1));
        assertThat(signUp(email, "Unverified User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);

        assertThat(confirm(first)).hasStatus(HttpStatus.BAD_REQUEST);
        // The void keeps the counters, so no new link goes out until the cooldown ends
        assertThat(outboxRowsFor(userId)).hasSize(1);
        CLOCK.setInstant(start.plus(COOLDOWN));
        assertThat(signUp(email, "Unverified User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(outboxRowsFor(userId)).hasSize(2);
        assertThat(confirm(latestToken(userId))).hasStatus(HttpStatus.NO_CONTENT);
    }

    private int failedCount(String email) {
        return jdbcTemplate.queryForObject("select coalesce(sum(failed_count), 0) from login_failures where email = ?",
                int.class, email);
    }

    private UUID signUpUnverified(String email) {
        assertThat(signUp(email, "Unverified User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        return userIdOf(email);
    }

    // The raw token as the newest outbox message for the user carries it
    private String latestToken(UUID userId) {
        String payload = outboxRowsFor(userId).stream()
                .max(Comparator.comparing(IdentityOutboxMessage::getSeq))
                .orElseThrow()
                .getPayloadJson();
        return objectMapper.readTree(payload).get("token").asText();
    }

    private MvcTestResult signUpWith(String email, String password, String displayName, String role) {
        return mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "email", email,
                        "password", password,
                        "displayName", displayName,
                        "role", role))));
    }

    private String displayNameOf(UUID userId) {
        return jdbcTemplate.queryForObject("select display_name from identity_users where id = ?",
                String.class, userId);
    }

    private MvcTestResult confirm(String token) {
        return confirm(token, PASSWORD);
    }

    private MvcTestResult confirm(String token, String password) {
        return mvc.perform(post("/api/auth/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token, "password", password))));
    }

    private MvcTestResult resend(String email) {
        return mvc.perform(post("/api/auth/verify/resend")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email))));
    }

    /** The 401 body without the request id, which differs on every request. */
    private String refusal(MvcTestResult result) throws Exception {
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        ObjectNode problem = (ObjectNode) objectMapper.readTree(body(result));
        problem.remove("requestId");
        return problem.toString();
    }

    private static String body(MvcTestResult result) throws Exception {
        return result.getResponse().getContentAsString();
    }

    // Every column of the row as one text, so a test can check no column holds a value
    private String rowText(String table, String column, UUID id) {
        return String.join("\n", jdbcTemplate.queryForList(
                "select row_to_json(t)::text from " + table + " t where " + column + " = ?", String.class, id));
    }

    private static String sha256Hex(String token) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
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
