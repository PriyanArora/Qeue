package io.github.priyanarora.qeue.identityservice.auth;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;
import io.github.priyanarora.qeue.identityservice.TestKeys;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@ExtendWith(OutputCaptureExtension.class)
class AuthIntegrationTests extends IdentityIntegrationTest {
    private static final String SEED_ORGANIZER = "organizer@qeue.local";
    private static final String SEED_PASSWORD = "LocalDevPassword1!";
    private static final String LENGTH_MESSAGE = "Password must be between 15 and 64 characters";
    private static final String INSERT_USER = "insert into identity_users "
            + "(id, email, password_hash, display_name, role, created_at, updated_at) "
            + "values (?, ?, '{bcrypt}hash', 'Direct Row', ?, now(), now())";
    private static final String OUTBOX_PAYLOAD = "select m.payload_json from identity_outbox_messages m "
            + "join identity_users u on u.id = m.aggregate_id where u.email = ?";

    @Autowired
    private JdbcTemplate jdbc;

    @ParameterizedTest
    @CsvSource({
            "Mixed@Example.com, ATTENDEE",
            "lower@example.com, ADMIN"
    })
    void databaseRejectsInvalidUserRow_AUTH12(String email, String role) {
        String uniqueEmail = UUID.randomUUID() + email;

        assertThatThrownBy(() -> jdbc.update(INSERT_USER, UUID.randomUUID(), uniqueEmail, role))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void storedHashCarriesBcryptPrefix_AUTH23() throws Exception {
        String email = randomEmail("prefix");
        assertThat(signUp(email, "Prefix User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);

        String hash = jdbc.queryForObject("select password_hash from identity_users where email = ?",
                String.class, email);

        assertThat(hash).startsWith("{bcrypt}$2");
    }

    @Test
    void databaseRejectsUnprefixedHash_AUTH23() {
        String insertUnprefixed = "insert into identity_users "
                + "(id, email, password_hash, display_name, role, created_at, updated_at) "
                + "values (?, ?, '$2a$10$abc', 'Direct Row', 'ATTENDEE', now(), now())";

        assertThatThrownBy(() -> jdbc.update(insertUnprefixed, UUID.randomUUID(), randomEmail("unprefixed")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void noSeedUsersWithoutLocalProfile_AUTH15() {
        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(SEED_ORGANIZER, SEED_PASSWORD))))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void logsInWithValidCredentials() throws Exception {
        String email = randomEmail("login");
        createVerifiedUser(email, "Login User", "ATTENDEE");

        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(email, PASSWORD))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.email", value -> assertThat(value).isEqualTo(email))
                .hasPathSatisfying("$.role", value -> assertThat(value).isEqualTo("ATTENDEE"))
                .hasPathSatisfying("$.accessToken", value -> assertThat(value).isNotEmpty());
    }

    @Test
    void rejectsInvalidLogin() throws Exception {
        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(randomEmail("missing"), "WrongPassword1!"))))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value)
                        .isEqualTo("Invalid email or password, or the email is not confirmed yet"));
    }

    @Test
    void nulCharacterIsBadRequest_ERR3() throws Exception {
        assertThat(signUp(randomEmail("nul"), "Nul\u0000User", "ATTENDEE"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Text contains a character that is not allowed"));
    }

    @Test
    void signUpRejectsNonAsciiEmail_AUTH12() throws Exception {
        assertThat(mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest("名前@example.com", "Non Ascii User", "ATTENDEE"))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPath("$.fields.email");
    }

    @Test
    void failedLoginLogCarriesNoEmail_OBS3(CapturedOutput output) throws Exception {
        String knownEmail = randomEmail("known");
        String unknownEmail = randomEmail("unknown");
        String wrongPassword = "WrongPassword1!";
        UUID userId = createVerifiedUser(knownEmail, "Known User", "ATTENDEE");

        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(knownEmail.toUpperCase(), wrongPassword))))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(unknownEmail, wrongPassword))))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(output.getAll())
                .contains("action=login_failed userId=" + userId)
                .contains("action=login_failed userId=none")
                .doesNotContainIgnoringCase(knownEmail)
                .doesNotContainIgnoringCase(unknownEmail)
                .doesNotContain(wrongPassword);
    }

    @Test
    void mixedCaseEmailLogsInAsSameAccount_AUTH12() throws Exception {
        String localPart = "mixed.case-" + UUID.randomUUID();
        String storedEmail = localPart + "@example.com";
        assertThat(signUp(" " + localPart.toUpperCase() + "@Example.COM ", "Mixed Case User", "ATTENDEE"))
                .hasStatus(HttpStatus.ACCEPTED);
        jdbc.update("update identity_users set email_verified_at = now() where email = ?", storedEmail);

        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(localPart + "@EXAMPLE.com", PASSWORD))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.email", value -> assertThat(value).isEqualTo(storedEmail));

        assertThat(signUp(storedEmail.toUpperCase(), "Mixed Case User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(jdbc.queryForObject("select count(*) from identity_users where email = ?", int.class, storedEmail))
                .isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
            "14, 10, ATTENDEE, $.fields.password",
            "15, 121, ATTENDEE, $.fields.displayName"
    })
    void rejectsPasswordUnderMinimumAndDisplayNameOverMaximum_AUTH12(int passwordLength,
                                                                      int displayNameLength,
                                                                      String role,
                                                                      String reportedAt) throws Exception {
        String request = objectMapper.writeValueAsString(Map.of(
                "email", randomEmail("limits"),
                "password", "p".repeat(passwordLength),
                "displayName", "n".repeat(displayNameLength),
                "role", role
        ));

        assertThat(mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPath(reportedAt);
    }

    @Test
    void rejectsUnknownRoleAsUnreadableBody_AUTH12() throws Exception {
        String request = registerRequest(randomEmail("role"), "Unknown Role User", "ADMIN");

        assertThat(mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request)))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Failed to read request"))
                .doesNotHavePath("$.fields");
    }

    static Stream<Arguments> passwordsBreakingOneRule() {
        return Stream.of(
                arguments("14 characters", "Tq7#mZp2Lw9!Rx", LENGTH_MESSAGE),
                arguments("65 characters", "Tq7#mZp2Lw9!Rx4".repeat(4) + "Tq7#m", LENGTH_MESSAGE),
                arguments("40 code points in 80 bytes", "é".repeat(40), "Password must be 72 bytes or fewer"),
                arguments("common password in changed case", "GOOGLE123GOOGLE", "Password is too common"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("passwordsBreakingOneRule")
    void rejectsShortLongOverByteLimitAndBlocklistedPasswords_AUTH12(String name, String password, String message)
            throws Exception {
        assertThat(mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(randomEmail("policy"), password))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Validation failed"))
                .hasPathSatisfying("$.fields.password", value -> assertThat(value).isEqualTo(message));
    }

    static Stream<Arguments> passwordsAtTheLimits() {
        return Stream.of(
                arguments("15 characters", "Tq7#mZp2Lw9!Rx4"),
                arguments("64 characters", "Tq7#mZp2Lw9!Rx4".repeat(4) + "Tq7#"),
                arguments("64 code points in exactly 72 bytes", "é".repeat(8) + "a".repeat(56)),
                arguments("15 emoji in 60 bytes", "\uD83D\uDD12".repeat(15)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("passwordsAtTheLimits")
    void acceptsPasswordsAtTheLimits_AUTH12(String name, String password) throws Exception {
        assertThat(mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(randomEmail("limit"), password))))
                .hasStatus(HttpStatus.ACCEPTED);
    }

    private String registerRequest(String email, String password) {
        return objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", password,
                "displayName", "Policy User",
                "role", "ATTENDEE"
        ));
    }

    @Test
    void unknownEmailGetsSameResponseAsWrongPasswordAndStillRunsBcrypt() throws Exception {
        String email = randomEmail("known");
        createVerifiedUser(email, "Known User", "ATTENDEE");

        String wrongPasswordBody = assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(email, "WrongPassword1!"))))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .actual().getResponse().getContentAsString();
        String unknownEmailBody = assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(randomEmail("unknown"), "WrongPassword1!"))))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .actual().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(unknownEmailBody).get("detail"))
                .isEqualTo(objectMapper.readTree(wrongPasswordBody).get("detail"));
        // One BCrypt check per login: the wrong password and the unknown email.
        verify(passwordEncoder, times(2)).matches(any(), anyString());
    }

    @Test
    void bcryptRunsOutsideTransaction_AUTH24() throws Exception {
        List<Boolean> transactionOpen = new CopyOnWriteArrayList<>();
        doAnswer(call -> {
            transactionOpen.add(TransactionSynchronizationManager.isActualTransactionActive());
            return call.callRealMethod();
        }).when(passwordEncoder).encode(any());
        doAnswer(call -> {
            transactionOpen.add(TransactionSynchronizationManager.isActualTransactionActive());
            return call.callRealMethod();
        }).when(passwordEncoder).matches(any(), any());
        String email = randomEmail("bcrypt");
        assertThat(signUp(email, "Bcrypt User", "ATTENDEE")).hasStatus(HttpStatus.ACCEPTED);
        String verifyToken = objectMapper.readTree(jdbc.queryForObject(OUTBOX_PAYLOAD, String.class, email))
                .get("token").asText();
        assertThat(mvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", verifyToken, "password", PASSWORD)))))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(email, PASSWORD))))
                .hasStatusOk();
        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(email, "WrongPassword1!"))))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(mvc.perform(post("/api/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email)))))
                .hasStatus(HttpStatus.ACCEPTED);
        String resetToken = objectMapper.readTree(jdbc.queryForObject(OUTBOX_PAYLOAD + " and m.event_type = ?",
                String.class, email, "PasswordResetRequested")).get("token").asText();
        assertThat(mvc.perform(post("/api/auth/password/reset")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", resetToken, "password", PASSWORD)))))
                .hasStatus(HttpStatus.NO_CONTENT);

        UUID userId = jdbc.queryForObject("select id from identity_users where email = ?", UUID.class, email);
        assertThat(mvc.perform(post("/api/auth/password/change")
                        .header("X-User-Id", userId)
                        .header("X-User-Email", email)
                        .header("X-User-Name", "Bcrypt User")
                        .header("X-User-Role", "ATTENDEE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("currentPassword", PASSWORD, "newPassword", "BrandNewPassword7!")))))
                .hasStatus(HttpStatus.NO_CONTENT);

        // Sign-up encodes, verify and each login match, reset encodes, change matches then encodes
        assertThat(transactionOpen).containsExactly(false, false, false, false, false, false, false);
    }

    @Test
    void issuesRs256TokenWithAudienceThatThePublicKeyVerifies_AUTH17() throws Exception {
        String email = randomEmail("token");
        UUID userId = createVerifiedUser(email, "Token User", "ORGANIZER");
        String accessToken = signIn(email);

        // Same checks the gateway runs: public key, RS256, issuer and audience
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(TestKeys.publicKey()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
                new JwtIssuerValidator("qeue-identity"),
                new JwtAudienceValidator("qeue-gateway")));
        Jwt jwt = decoder.decode(accessToken);

        assertThat(jwt.getHeaders()).containsEntry("alg", "RS256");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("qeue-identity");
        assertThat(jwt.getAudience()).containsExactly("qeue-gateway");
        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsString("email")).isEqualTo(email);
        assertThat(jwt.getClaimAsString("name")).isEqualTo("Token User");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("ORGANIZER");
        assertThat(jwt.getIssuedAt()).isNotNull();
        assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt().plusSeconds(59 * 60));
    }

    @Test
    void returnsCurrentUserFromGatewayHeader() throws Exception {
        String email = randomEmail("me");
        UUID userId = createVerifiedUser(email, "Me User", "ORGANIZER");

        assertThat(mvc.perform(get("/api/auth/me")
                        .header("X-User-Id", userId)
                        .header("X-User-Email", email)
                        .header("X-User-Name", "Me User")
                        .header("X-User-Role", "ORGANIZER")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.email", value -> assertThat(value).isEqualTo(email))
                .hasPathSatisfying("$.displayName", value -> assertThat(value).isEqualTo("Me User"))
                .hasPathSatisfying("$.role", value -> assertThat(value).isEqualTo("ORGANIZER"));
    }

    @Test
    void deletedUserIsUnauthorizedOnMe_AUTH11() throws Exception {
        String email = randomEmail("gone");
        UUID userId = createVerifiedUser(email, "Gone User", "ATTENDEE");
        userRepository.deleteById(userId);

        assertThat(mvc.perform(get("/api/auth/me")
                        .header("X-User-Id", userId)
                        .header("X-User-Email", email)
                        .header("X-User-Name", "Gone User")
                        .header("X-User-Role", "ATTENDEE")))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Current user no longer exists"));
    }

    @Test
    void currentUserWithoutGatewayHeaderIsUnauthorized() throws Exception {
        assertThat(mvc.perform(get("/api/auth/me")))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Sign-in is required"))
                .hasPathSatisfying("$.instance", value -> assertThat(value).isEqualTo("/api/auth/me"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "organizer"})
    void unknownRoleHeaderIsUnauthorized_AUTH10(String role) throws Exception {
        String email = randomEmail("role");
        UUID userId = createVerifiedUser(email, "Role User", "ORGANIZER");

        assertThat(mvc.perform(get("/api/auth/me")
                        .header("X-User-Id", userId)
                        .header("X-User-Email", email)
                        .header("X-User-Name", "Role User")
                        .header("X-User-Role", role)))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Sign-in is required"));
    }

    @Test
    void malformedIdReturnsProblem_ERR8() throws Exception {
        assertThat(mvc.perform(get("/api/auth/me")
                        .header("X-User-Id", "not-a-uuid")
                        .header("X-User-Email", "a@example.com")
                        .header("X-User-Name", "A")
                        .header("X-User-Role", "ORGANIZER")))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void uncontractedPathFailsTheContractCheck_ERR8() {
        assertThat(mvc.get().uri("/api/not-in-contract"))
                .failure()
                .hasMessageContaining("No API path found");
    }

    @Test
    void wrongMethodReturnsProblem_ERR8() throws Exception {
        MvcTestResult result = mvc.perform(delete("/api/auth/login"));

        assertThat(result)
                .hasStatus(HttpStatus.METHOD_NOT_ALLOWED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo(405));
        assertMatchesDefaultProblem(result.getResponse());
    }
}
