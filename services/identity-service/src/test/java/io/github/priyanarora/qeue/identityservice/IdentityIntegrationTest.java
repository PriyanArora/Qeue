package io.github.priyanarora.qeue.identityservice;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.mockmvc.MockMvcResponse;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.Response;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import com.atlassian.oai.validator.whitelist.ValidationErrorsWhitelist;
import io.github.priyanarora.qeue.identityservice.account.LoginLockout;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.threeten.extra.MutableClock;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.allOf;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.messageHasKey;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.responseStatusIs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** One fixture for every identity integration test, so Spring builds one cached context. */
@SpringBootTest(properties = {
        "identity.jwt.issuer=qeue-identity",
        "identity.jwt.expiration-minutes=60"
})
@Import({TestcontainersConfiguration.class, IdentityIntegrationTest.ContractCheck.class})
@AutoConfigureMockMvc
@AutoConfigureMetrics
public abstract class IdentityIntegrationTest {
    private static final String PATH_MISSING = "validation.request.path.missing";
    private static final String METHOD_NOT_ALLOWED = "validation.request.operation.notAllowed";
    private static final String ACTUATOR = "/actuator/";
    private static final String RESPONSE_EMAIL_FORMAT = "validation.response.body.schema.format.email";
    private static final String SEED_DOMAIN = "@qeue.local";
    // Any GET operation works here because every operation shares the same default Problem response
    private static final String PROBLEM_OPERATION = "/api/auth/me";
    // Tests send bad requests on purpose, so only the request's path and method are checked
    private static final OpenApiInteractionValidator CONTRACT = OpenApiInteractionValidator
            .createForSpecificationUrl("../../contracts/openapi/identity-api.yaml")
            .withLevelResolver(LevelResolver.create()
                    .withLevel("validation.request", ValidationReport.Level.IGNORE)
                    .withLevel(PATH_MISSING, ValidationReport.Level.ERROR)
                    .withLevel(METHOD_NOT_ALLOWED, ValidationReport.Level.ERROR)
                    .build())
            .withWhitelist(ValidationErrorsWhitelist.create()
                    .withRule("A 405 has no operation, so its body is checked against default",
                            allOf(messageHasKey(METHOD_NOT_ALLOWED), responseStatusIs(405)))
                    .withRule("Seed users sit on the reserved .local domain, which the email format check rejects",
                            allOf(messageHasKey(RESPONSE_EMAIL_FORMAT),
                                    (message, operation, request, response) -> isSeedUser(response)))
                    .withRule("Actuator is not part of the API contract",
                            allOf(messageHasKey(PATH_MISSING),
                                    (message, operation, request, response) -> request.getPath().startsWith(ACTUATOR))))
            .build();
    protected static final String PASSWORD = "ValidPassword1!";
    // The one clock every identity bean reads, moved by tests and reset before each
    protected static final MutableClock CLOCK = MutableClock.epochUTC();

    /** Checks every MockMvc response against the identity contract. */
    @TestConfiguration(proxyBeanMethods = false)
    static class ContractCheck {
        @Bean
        MockMvcBuilderCustomizer matchesContract() {
            return builder -> builder.alwaysExpect(openApi().isValid(CONTRACT));
        }
    }

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @MockitoSpyBean
    protected PasswordEncoder passwordEncoder;

    @MockitoSpyBean
    protected LoginLockout loginLockout;

    @TestBean
    private Clock clock;

    static Clock clock() {
        return CLOCK;
    }

    // Whole milliseconds, so Postgres stores the instant exactly
    @BeforeEach
    void resetClock() {
        CLOCK.setInstant(Instant.now().truncatedTo(ChronoUnit.MILLIS));
    }

    // Goes through the base64: mapping in application.properties, as Compose and k8s set it
    @DynamicPropertySource
    static void signingKey(DynamicPropertyRegistry registry) {
        registry.add("IDENTITY_JWT_PRIVATE_KEY", TestKeys::base64PrivatePem);
    }

    /** A user who signed up through the API. */
    protected record SignedUp(UUID userId, String accessToken) {
    }

    protected SignedUp signUp(String email, String displayName, String role) throws Exception {
        MvcTestResult result = mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerRequest(email, displayName, role)));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new SignedUp(UUID.fromString(body.get("userId").asText()), body.get("accessToken").asText());
    }

    /** Checks a response that has no operation of its own, such as a 405 or a 500, against default. */
    protected static void assertMatchesDefaultProblem(MockHttpServletResponse response) {
        ValidationReport report = CONTRACT.validateResponse(PROBLEM_OPERATION, Request.Method.GET,
                MockMvcResponse.of(response));
        assertThat(report.getMessages()).isEmpty();
    }

    private static boolean isSeedUser(Response response) {
        try {
            return response.getResponseBody().orElseThrow().toString(StandardCharsets.UTF_8).contains(SEED_DOMAIN);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    protected String registerRequest(String email, String displayName, String role) {
        return objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", PASSWORD,
                "displayName", displayName,
                "role", role
        ));
    }

    protected String loginRequest(String email, String password) {
        return objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", password
        ));
    }

    protected static String randomEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@example.com";
    }
}
