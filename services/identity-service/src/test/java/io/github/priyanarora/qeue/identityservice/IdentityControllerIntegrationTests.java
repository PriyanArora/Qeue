package io.github.priyanarora.qeue.identityservice;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "identity.jwt.issuer=qeue-identity",
        "identity.jwt.expiration-minutes=60"
})
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class IdentityControllerIntegrationTests {
    // The gateway checks the bearer token on /me and forwards X-User-Id.
    private static final ResultMatcher MATCHES_CONTRACT = openApi().isValid(OpenApiInteractionValidator
            .createForSpecificationUrl("../../contracts/openapi/identity-api.yaml")
            .withLevelResolver(LevelResolver.create().withLevel("validation.request.security", ValidationReport.Level.IGNORE).build())
            .build());

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HealthEndpointGroups healthGroups;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoSpyBean
    private PasswordEncoder passwordEncoder;

    // Goes through the base64: mapping in application.properties, as Compose and k8s set it
    @DynamicPropertySource
    static void signingKey(DynamicPropertyRegistry registry) {
        registry.add("IDENTITY_JWT_PRIVATE_KEY", TestKeys::base64PrivatePem);
    }

    @Test
    void registersUserAndReturnsToken() throws Exception {
        String email = randomEmail("register");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email, "Register User", "ORGANIZER")))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("ORGANIZER"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void rejectsDuplicateEmail() throws Exception {
        String email = randomEmail("duplicate");
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email, "Duplicate User", "ATTENDEE")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email.toUpperCase(), "Duplicate User", "ATTENDEE")))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Email is already registered"));
    }

    @Test
    void logsInWithValidCredentials() throws Exception {
        String email = randomEmail("login");
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email, "Login User", "ATTENDEE")))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(email, "ValidPassword1!")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("ATTENDEE"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void rejectsInvalidLogin() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(randomEmail("missing"), "WrongPassword1!")))
                .andExpect(status().isUnauthorized())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void rejectsPasswordLongerThanBcryptLimit() throws Exception {
        String request = objectMapper.writeValueAsString(Map.of(
                "email", randomEmail("long-password"),
                "password", "a".repeat(73),
                "displayName", "Long Password User",
                "role", "ATTENDEE"
        ));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.fields.password").value("Password must be between 8 and 72 characters"));
    }

    @Test
    void signUpRejectsNonAsciiEmail_AUTH12() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest("名前@example.com", "Non Ascii User", "ATTENDEE")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.fields.email").exists());
    }

    @Test
    void mixedCaseEmailLogsInAsSameAccount_AUTH12() throws Exception {
        String localPart = "mixed.case-" + UUID.randomUUID();
        String storedEmail = localPart + "@example.com";
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(" " + localPart.toUpperCase() + "@Example.COM ", "Mixed Case User", "ATTENDEE")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(storedEmail));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(localPart + "@EXAMPLE.com", "ValidPassword1!")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(storedEmail));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(storedEmail.toUpperCase(), "Mixed Case User", "ATTENDEE")))
                .andExpect(status().isConflict());
    }

    @ParameterizedTest
    @CsvSource({
            "7, 10, ATTENDEE, $.fields.password",
            "8, 121, ATTENDEE, $.fields.displayName"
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

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath(reportedAt).exists());
    }

    @Test
    void rejectsUnknownRoleAsUnreadableBody_AUTH12() throws Exception {
        String request = registerRequest(randomEmail("role"), "Unknown Role User", "ADMIN");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Failed to read request"))
                .andExpect(jsonPath("$.fields").doesNotExist());
    }

    @Test
    void rejectsNonAsciiPasswordOverBcryptByteLimit() throws Exception {
        // 40 characters pass @Size but are 80 UTF-8 bytes.
        String request = objectMapper.writeValueAsString(Map.of(
                "email", randomEmail("byte-password"),
                "password", "é".repeat(40),
                "displayName", "Byte Password User",
                "role", "ATTENDEE"
        ));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.fields.passwordWithinBcryptLimit").value("Password must be 72 bytes or fewer"));
    }

    @Test
    void unknownEmailGetsSameResponseAsWrongPasswordAndStillRunsBcrypt() throws Exception {
        String email = randomEmail("known");
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email, "Known User", "ATTENDEE")))
                .andExpect(status().isCreated());

        String wrongPasswordBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(email, "WrongPassword1!")))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownEmailBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(randomEmail("unknown"), "WrongPassword1!")))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(unknownEmailBody).get("detail"))
                .isEqualTo(objectMapper.readTree(wrongPasswordBody).get("detail"));
        // One BCrypt check per login: the wrong password and the unknown email.
        verify(passwordEncoder, times(2)).matches(any(), anyString());
    }

    @Test
    void issuesRs256TokenWithAudienceThatThePublicKeyVerifies_AUTH17() throws Exception {
        String email = randomEmail("token");
        String registerResponse = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email, "Token User", "ORGANIZER")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var body = objectMapper.readTree(registerResponse);

        // Same checks the gateway runs: public key, RS256, issuer and audience
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(TestKeys.publicKey()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(
                new JwtIssuerValidator("qeue-identity"),
                new JwtAudienceValidator("qeue-gateway")));
        Jwt jwt = decoder.decode(body.get("accessToken").asText());

        assertThat(jwt.getHeaders()).containsEntry("alg", "RS256");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("qeue-identity");
        assertThat(jwt.getAudience()).containsExactly("qeue-gateway");
        assertThat(jwt.getSubject()).isEqualTo(body.get("userId").asText());
        assertThat(jwt.getClaimAsString("email")).isEqualTo(email);
        assertThat(jwt.getClaimAsString("name")).isEqualTo("Token User");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("ORGANIZER");
        assertThat(jwt.getIssuedAt()).isNotNull();
        assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt().plusSeconds(59 * 60));
    }

    @Test
    void returnsCurrentUserFromGatewayHeader() throws Exception {
        String email = randomEmail("me");
        String registerResponse = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email, "Me User", "ORGANIZER")))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();

        String userId = objectMapper.readTree(registerResponse).get("userId").asText();

        mockMvc.perform(get("/api/auth/me")
                        .header("X-User-Id", userId)
                        .header("X-User-Email", email)
                        .header("X-User-Name", "Me User")
                        .header("X-User-Role", "ORGANIZER"))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.displayName").value("Me User"))
                .andExpect(jsonPath("$.role").value("ORGANIZER"));
    }

    @Test
    void currentUserWithoutGatewayHeaderIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Sign-in is required"))
                .andExpect(jsonPath("$.instance").value("/api/auth/me"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "organizer"})
    void unknownRoleHeaderIsUnauthorized_AUTH10(String role) throws Exception {
        String email = randomEmail("role");
        String registerResponse = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerRequest(email, "Role User", "ORGANIZER")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String userId = objectMapper.readTree(registerResponse).get("userId").asText();

        mockMvc.perform(get("/api/auth/me")
                        .header("X-User-Id", userId)
                        .header("X-User-Email", email)
                        .header("X-User-Name", "Role User")
                        .header("X-User-Role", role))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Sign-in is required"));
    }

    @Test
    void badUserIdHeaderIsUnauthorizedNotServerError() throws Exception {
        mockMvc.perform(get("/api/auth/me")
                        .header("X-User-Id", "not-a-uuid")
                        .header("X-User-Email", "a@example.com")
                        .header("X-User-Name", "A")
                        .header("X-User-Role", "ORGANIZER"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void wrongHttpMethodIsMethodNotAllowedNotServerError() throws Exception {
        mockMvc.perform(delete("/api/auth/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void readinessChecksTheDatabaseButLivenessDoesNot() {
        assertThat(healthGroups.get("readiness").isMember("db")).isTrue();
        assertThat(healthGroups.get("liveness").isMember("db")).isFalse();
    }

    @Test
    void exposesReadinessAndLivenessProbes() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    private String registerRequest(String email, String displayName, String role) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", "ValidPassword1!",
                "displayName", displayName,
                "role", role
        ));
    }

    private String loginRequest(String email, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", password
        ));
    }

    private String randomEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@example.com";
    }
}
