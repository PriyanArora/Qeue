package io.github.priyanarora.qeue.identityservice;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** One fixture for every identity integration test, so Spring builds one cached context. */
@SpringBootTest(properties = {
        "identity.jwt.issuer=qeue-identity",
        "identity.jwt.expiration-minutes=60"
})
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
public abstract class IdentityIntegrationTest {
    // The gateway checks the bearer token on /me and forwards X-User-Id.
    protected static final ResultMatcher MATCHES_CONTRACT = openApi().isValid(OpenApiInteractionValidator
            .createForSpecificationUrl("../../contracts/openapi/identity-api.yaml")
            .withLevelResolver(LevelResolver.create()
                    .withLevel("validation.request.security", ValidationReport.Level.IGNORE)
                    .build())
            .build());
    protected static final String PASSWORD = "ValidPassword1!";

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @MockitoSpyBean
    protected PasswordEncoder passwordEncoder;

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
        assertThat(result).hasStatus(HttpStatus.CREATED).matches(MATCHES_CONTRACT);
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new SignedUp(UUID.fromString(body.get("userId").asText()), body.get("accessToken").asText());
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
