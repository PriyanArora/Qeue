package io.github.priyanarora.qeue.gatewayservice;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

// RANDOM_PORT because the mock servlet skips the ERROR dispatch, which the unknown-path test needs
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "gateway.jwt.issuer=" + GatewayRoutingIntegrationTests.ISSUER
})
@AutoConfigureMockMvc
@AutoConfigureMetrics
@ExtendWith(OutputCaptureExtension.class)
class GatewayRoutingIntegrationTests {
    static final String ISSUER = "test-issuer";
    // The default audience in application.properties
    private static final String AUDIENCE = "qeue-gateway";
    private static final String OLD_SHARED_SECRET = "test-gateway-secret-minimum-32-characters";
    private static final KeyPair ANOTHER_KEY = TestKeys.generate();
    private static final UUID USER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    private static final String NAME = "Zoë 李";
    private static final String EVENT_ID = "11111111-1111-1111-1111-111111111001";
    private static final JsonMapper JSON = new JsonMapper();
    // Surefire runs from the service folder, so the contracts sit two levels up
    private static final Path CONTRACTS = Path.of("../../contracts/openapi");
    private static final List<String> CONTRACT_SERVICES = List.of("identity", "event", "registration");
    private static final Set<String> HTTP_METHODS = Set.of("get", "post", "put", "patch", "delete");
    private static final int CONTRACT_OPERATIONS = 50;
    private static final String PATH_PARAMETER = "\\{[^}]+}";
    private static final String PATH_ID = "22222222-2222-2222-2222-222222222002";
    private static final String CONFLICT_PATH = "/api/events/33333333-3333-3333-3333-333333333003/sessions";
    private static final String CONFLICT_BODY =
            "{\"type\":\"about:blank\",\"title\":\"Conflict\",\"status\":409,\"detail\":\"from the service\"}";
    private static final String ANONYMOUS = "anonymous";
    private static final List<String> ROLES_TO_TRY = List.of(ANONYMOUS, "ATTENDEE", "ORGANIZER");
    private static final List<String> SIGNED_IN_ROLES = List.of("ATTENDEE", "ORGANIZER");
    private static final Map<String, Integer> DOWNSTREAM_STATUS = Map.of("POST", 201);
    private static final String NOT_ADMITTED = "nobody";
    private static final Set<String> PUBLIC_OPERATIONS = Set.of(
            "POST /api/auth/register",
            "POST /api/auth/login",
            "POST /api/auth/verify",
            "POST /api/auth/verify/resend",
            "POST /api/auth/password/forgot",
            "POST /api/auth/password/reset",
            "GET /api/events",
            "GET /api/events/{eventId}",
            "GET /api/events/{eventId}/registration-questions",
            "GET /api/events/{eventId}/registration-types",
            "GET /api/events/{eventId}/speakers",
            "GET /api/events/{eventId}/sessions",
            "GET /api/events/{eventId}/surveys/active",
            "GET /api/events/{eventId}/availability");

    private static final BlockingQueue<Received> received = new LinkedBlockingQueue<>();
    private static final HttpServer identity = downstream("identity");
    private static final HttpServer event = downstream("event");
    private static final HttpServer registration = downstream("registration");

    @Autowired
    private MockMvcTester mvc;

    // Reads a bodyless request's empty stream to the end so Tomcat reports it finished and no body is forwarded
    @TestConfiguration(proxyBeanMethods = false)
    static class FinishedEmptyBody {
        private static final RequestPostProcessor FINISH_EMPTY_BODY = request -> {
            Optional.of(request)
                    .filter(bodyless -> bodyless.getContentAsByteArray() == null)
                    .ifPresent(FinishedEmptyBody::readToEnd);
            return request;
        };

        private static void readToEnd(MockHttpServletRequest request) {
            try {
                request.getInputStream().read();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Bean
        MockMvcBuilderCustomizer finishedEmptyBody() {
            return builder -> builder.defaultRequest(get("/").with(FINISH_EMPTY_BODY));
        }
    }

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registry) {
        registry.add("IDENTITY_SERVICE_URL", () -> url(identity));
        registry.add("EVENT_SERVICE_URL", () -> url(event));
        registry.add("REGISTRATION_SERVICE_URL", () -> url(registration));
        registry.add("IDENTITY_JWT_PUBLIC_KEY", TestKeys::base64PublicPem);
    }

    @AfterAll
    static void stopDownstreams() {
        Stream.of(identity, event, registration).forEach(server -> server.stop(0));
    }

    @BeforeEach
    void clearReceived() {
        received.clear();
    }

    @Test
    void routesPublicEventListWithoutToken() throws Exception {
        assertThat(mvc.perform(get("/api/events")))
                .hasStatusOk()
                .bodyJson()
                .isLenientlyEqualTo("{\"service\":\"event\"}");

        assertThat(nextReceived().uri()).isEqualTo("/api/events");
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/auth/login, anonymous, identity",
            "GET, /api/auth/me, ATTENDEE, identity",
            "POST, /api/auth/password/change, ATTENDEE, identity",
            "POST, /api/auth/password/change, ORGANIZER, identity",
            "POST, /api/events/" + EVENT_ID + "/registrations, ATTENDEE, registration",
            "POST, /api/events/" + EVENT_ID + "/surveys/s1/responses, ATTENDEE, registration",
            "GET, /api/me/registrations, ATTENDEE, registration",
            "GET, /api/organizer/events/" + EVENT_ID + "/registrations/export.csv, ORGANIZER, registration",
            "POST, /api/organizer/events/" + EVENT_ID + "/check-in, ORGANIZER, registration",
            "GET, /api/organizer/events/" + EVENT_ID + "/analytics, ORGANIZER, registration",
            "GET, /api/organizer/events/" + EVENT_ID + "/surveys/s1/responses, ORGANIZER, registration",
            "GET, /api/events/" + EVENT_ID + "/registration-types, anonymous, event",
            "GET, /api/organizer/events/" + EVENT_ID + "/surveys, ORGANIZER, event"
    })
    void routesEachPathToItsService(String method, String path, String role, String service) throws Exception {
        assertThat(mvc.perform(operation(method, path, role))).hasStatus2xxSuccessful();

        Received forwarded = nextReceived();
        assertThat(forwarded.service()).isEqualTo(service);
        assertThat(forwarded.uri()).isEqualTo(path);
    }

    @Test
    void forwardsBodylessRequestWithoutBody() throws Exception {
        assertThat(mvc.perform(get("/api/events")))
                .hasStatusOk();

        Headers forwarded = nextReceived().headers();
        assertThat(forwarded.containsKey("Transfer-Encoding")).isFalse();
        assertThat(forwarded.containsKey("Content-Length")).isFalse();
    }

    @Test
    void serviceErrorBodyPassesThroughUnchanged_ERR6() throws Exception {
        event.createContext(CONFLICT_PATH, exchange -> {
            byte[] body = CONFLICT_BODY.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            exchange.sendResponseHeaders(HttpStatus.CONFLICT.value(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        assertThat(mvc.perform(get(CONFLICT_PATH)))
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .hasBodyTextEqualTo(CONFLICT_BODY);
    }

    @Test
    void rejectsOrganizerRouteWithoutTokenAsProblemDetail() throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader("WWW-Authenticate", "Bearer")
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo(401))
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo("Unauthorized"))
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Missing, invalid or expired token"))
                .hasPathSatisfying("$.instance", value -> assertThat(value).isEqualTo("/api/organizer/events"));
    }

    @ParameterizedTest(name = "{0} with Authorization [{1}]")
    @CsvSource({
            "/api/auth/me, ''",
            "/api/me/registrations, ''",
            "/api/auth/me, Basic dXNlcjpwYXNz"
    })
    void anonymousCallerOnSignedInRouteIsAskedToSignIn_AUTH19(String path, String authorization) throws Exception {
        assertThat(mvc.perform(get(path).header("Authorization", authorization)))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader("WWW-Authenticate", "Bearer")
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.instance", value -> assertThat(value).isEqualTo(path));

        assertThat(received).isEmpty();
    }

    @Test
    void anonymousCallerSeesRealErrorStatusNotUnauthorized() throws Exception {
        // Spring Security's firewall rejects the semicolon with sendError(400), which dispatches to /error.
        URI matrixUri = URI.create("http://localhost:" + port + "/api/events;x=1");
        HttpRequest request = HttpRequest.newBuilder(matrixUri).build();

        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(400);
        }
    }

    @Test
    void rejectsOrganizerRouteWithAttendeeToken() throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events")
                        .header("Authorization", "Bearer " + validToken("ATTENDEE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")))
                .hasStatus(HttpStatus.FORBIDDEN)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Insufficient role"));
    }

    @Test
    void wrongRoleIsLoggedWithUserId_OBS3(CapturedOutput output) throws Exception {
        assertThat(mvc.perform(get("/api/organizer/events")
                        .header("Authorization", "Bearer " + validToken("ATTENDEE"))))
                .hasStatus(HttpStatus.FORBIDDEN);

        assertThat(output.getAll())
                .contains("action=forbidden userId=" + USER_ID + " method=GET path=/api/organizer/events");
    }

    @Test
    void rejectedTokenIsLogged_OBS3(CapturedOutput output) throws Exception {
        String expired = sign(TestKeys.PAIR, claims(ISSUER, "ORGANIZER", NAME, Instant.now().minusSeconds(3600)));

        assertThat(mvc.perform(get("/api/events").header("Authorization", "Bearer " + expired)))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(mvc.perform(get("/api/organizer/events"))).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(output.getAll())
                .contains("action=unauthorized reason=invalid_token method=GET path=/api/events")
                .contains("action=unauthorized reason=missing_token method=GET path=/api/organizer/events")
                .doesNotContain(expired);
    }

    @Test
    void rejectsAttendeeRouteWithOrganizerToken() throws Exception {
        assertThat(mvc.perform(post("/api/events/" + EVENT_ID + "/registrations")
                        .header("Authorization", "Bearer " + validToken("ORGANIZER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    static Stream<Arguments> badTokens() {
        Instant later = Instant.now().plusSeconds(3600);
        Instant earlier = Instant.now().minusSeconds(3600);
        return Stream.of(
                Arguments.of("malformed", "invalid-token"),
                Arguments.of("expired", sign(TestKeys.PAIR, claims(ISSUER, "ORGANIZER", NAME, earlier))),
                Arguments.of("wrong issuer", sign(TestKeys.PAIR, claims("someone-else", "ORGANIZER", NAME, later))),
                Arguments.of("re-signed with another key", sign(ANOTHER_KEY, claims(ISSUER, "ORGANIZER", NAME, later))),
                Arguments.of("unknown role", sign(TestKeys.PAIR, claims(ISSUER, "ADMIN", NAME, later))),
                Arguments.of("blank name", sign(TestKeys.PAIR, claims(ISSUER, "ORGANIZER", " ", later))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("badTokens")
    void rejectsBadTokenEvenOnPublicRoute(String reason, String token) throws Exception {
        assertThat(mvc.perform(get("/api/events").header("Authorization", "Bearer " + token)))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(received).isEmpty();
    }

    static Stream<Arguments> nonRs256Tokens() {
        JwtClaimsSet claims = claims(ISSUER, "ORGANIZER", NAME, Instant.now().plusSeconds(3600)).build();
        byte[] oldSecret = OLD_SHARED_SECRET.getBytes(StandardCharsets.UTF_8);
        byte[] publicKey = TestKeys.publicPem().getBytes(StandardCharsets.US_ASCII);
        return Stream.of(
                Arguments.of("HS256 under the old shared secret", hs256(oldSecret, claims)),
                Arguments.of("HS256 keyed with the public key", hs256(publicKey, claims)),
                Arguments.of("alg none", unsigned(claims)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nonRs256Tokens")
    void gatewayRejectsHs256AndUnsignedTokens_AUTH4(String reason, String token) throws Exception {
        assertThat(mvc.perform(get("/api/events").header("Authorization", "Bearer " + token)))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(received).isEmpty();
    }

    static Stream<Arguments> otherAudiences() {
        Instant later = Instant.now().plusSeconds(3600);
        return Stream.of(
                Arguments.of("another audience",
                        sign(TestKeys.PAIR, claims(ISSUER, "ORGANIZER", NAME, later).audience(List.of("another-api")))),
                Arguments.of("no audience",
                        sign(TestKeys.PAIR, claims(ISSUER, "ORGANIZER", NAME, later)
                                .claims(all -> all.remove("aud")))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("otherAudiences")
    void gatewayRejectsTokenForAnotherAudience_AUTH17(String reason, String token) throws Exception {
        assertThat(mvc.perform(get("/api/events").header("Authorization", "Bearer " + token)))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(received).isEmpty();
    }

    static Stream<Arguments> invalidTokens() {
        Instant later = Instant.now().plusSeconds(3600);
        Instant earlier = Instant.now().minusSeconds(3600);
        return Stream.of(
                Arguments.of("malformed", "invalid-token"),
                Arguments.of("expired", sign(TestKeys.PAIR, claims(ISSUER, "ORGANIZER", NAME, earlier))),
                Arguments.of("wrong audience",
                        sign(TestKeys.PAIR, claims(ISSUER, "ORGANIZER", NAME, later)
                                .audience(List.of("another-api")))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTokens")
    void badTokenChallengeCarriesInvalidTokenError_AUTH19(String reason, String token) throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader("WWW-Authenticate", "Bearer error=\"invalid_token\"")
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo(401))
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo("Unauthorized"))
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Missing, invalid or expired token"))
                .hasPathSatisfying("$.instance", value -> assertThat(value).isEqualTo("/api/organizer/events"));
    }

    @Test
    void forwardsVerifiedUserHeadersInsteadOfClientCopies() throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events")
                        .header("Authorization", "Bearer " + validToken("ORGANIZER"))
                        .header("X-User-Id", "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb2")
                        .header("X-User-Role", "ATTENDEE")
                        .header("X-User-Name", "Mallory")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .isLenientlyEqualTo("{\"service\":\"event\"}");

        Headers headers = nextReceived().headers();
        assertThat(headers.get("X-User-Id")).containsExactly(USER_ID.toString());
        assertThat(headers.get("X-User-Email")).containsExactly("organizer@example.com");
        assertThat(headers.get("X-User-Role")).containsExactly("ORGANIZER");
        assertThat(headers.get("X-User-Name")).containsExactly("Zo%C3%AB+%E6%9D%8E");
        assertThat(headers.containsKey("Authorization")).isFalse();
    }

    @Test
    void dropsSpoofedUserHeadersOnAnonymousPublicGet() throws Exception {
        assertThat(mvc.perform(get("/api/events")
                        .header("X-User-Id", USER_ID.toString())
                        .header("X-User-Email", "organizer@example.com")
                        .header("X-User-Role", "ORGANIZER")))
                .hasStatusOk();

        assertThat(nextReceived().headers().keySet())
                .noneMatch(name -> name.toLowerCase().startsWith("x-user-"));
    }

    @Test
    void gatewayDropsClientForwardedHeaders_AUTH22() throws Exception {
        assertThat(mvc.perform(get("/api/events")
                        .header("Forwarded", "for=6.6.6.6;proto=https")
                        .header("X-Forwarded-For", "6.6.6.6")
                        .header("X-Forwarded-Proto", "https")
                        .header("X-Forwarded-Host", "evil.example")
                        .header("X-Forwarded-Port", "443")
                        .header("X-Forwarded-Prefix", "/evil")))
                .hasStatusOk();

        assertThat(nextReceived().headers().keySet())
                .noneMatch(name -> name.equalsIgnoreCase("forwarded") || name.toLowerCase().startsWith("x-forwarded-"));
    }

    static Stream<Arguments> contractOperations() {
        List<Arguments> operations = CONTRACT_SERVICES.stream()
                .flatMap(service -> readPaths(service).entrySet().stream()
                        .flatMap(path -> ((Map<?, ?>) path.getValue()).keySet().stream()
                                .map(String::valueOf)
                                .filter(HTTP_METHODS::contains)
                                .map(method -> Arguments.of(service, method.toUpperCase(), path.getKey()))))
                .toList();

        assertThat(operations).as("operations read from the contracts").hasSize(CONTRACT_OPERATIONS);
        return operations.stream();
    }

    @ParameterizedTest(name = "{1} {2}")
    @MethodSource("contractOperations")
    void everyContractOperationReachesItsService_AUTH5(String service, String method, String template)
            throws Exception {
        String path = template.replaceAll(PATH_PARAMETER, PATH_ID);
        String admittedAs = ROLES_TO_TRY.stream()
                .filter(role -> mvc.perform(operation(method, path, role)).getResponse().getStatus() / 100 == 2)
                .findFirst()
                .orElse(NOT_ADMITTED);

        assertThat(admittedAs)
                .as("first role admitted to %s %s", method, path)
                .isEqualTo(firstAdmittedRole(method, template));
        Received reached = nextReceived();
        assertThat(reached.service()).isEqualTo(service);
        assertThat(reached.uri()).isEqualTo(path);
    }

    static Stream<Arguments> unknownOperations() {
        return unknownOperationSamples()
                .flatMap(sample -> SIGNED_IN_ROLES.stream().map(role -> Arguments.of(sample[0], sample[1], role)));
    }

    static Stream<Arguments> anonymousUnknownOperations() {
        return unknownOperationSamples().map(sample -> Arguments.of(sample[0], sample[1]));
    }

    private static Stream<String[]> unknownOperationSamples() {
        String id = PATH_ID;
        return Stream.of(
                        "GET /api/unknown",
                        "POST /api/auth/logout",
                        "GET /api/auth/register",
                        "GET /api/auth/verify",
                        "GET /api/auth/password/reset",
                        "POST /api/auth/password",
                        "DELETE /api/events/" + id,
                        "GET /api/events/" + id + "/unknown",
                        "GET /api/registrations/" + id,
                        "DELETE /api/registrations/" + id,
                        "PATCH /api/organizer/events/" + id,
                        "GET /api/organizer/events/" + id + "/unknown",
                        "GET /actuator/env")
                .map(sample -> sample.split(" "));
    }

    @ParameterizedTest(name = "{0} {1} as {2}")
    @MethodSource("unknownOperations")
    void unknownOperationsAreDeniedAndNeverForwarded_AUTH5(String method, String path, String role) {
        assertThat(mvc.perform(operation(method, path, role)))
                .hasStatus(HttpStatus.FORBIDDEN)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(received).isEmpty();
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("anonymousUnknownOperations")
    void unknownOperationsAskAnonymousCallersToSignIn_AUTH5(String method, String path) {
        assertThat(mvc.perform(operation(method, path, ANONYMOUS)))
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasHeader("WWW-Authenticate", "Bearer")
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);

        assertThat(received).isEmpty();
    }

    @Test
    void forwardsClientRequestId() throws Exception {
        assertThat(mvc.perform(get("/api/events").header("X-Request-ID", "abc-123")))
                .hasHeader("X-Request-ID", "abc-123");

        assertThat(nextReceived().headers().get("X-Request-ID")).containsExactly("abc-123");
    }

    @Test
    void generatesRequestIdWhenMissing() throws Exception {
        assertGeneratedRequestId(mvc.perform(get("/api/events")).getResponse().getHeader("X-Request-ID"));
    }

    @Test
    void generatesRequestIdWhenUnsafe() throws Exception {
        assertGeneratedRequestId(mvc.perform(get("/api/events").header("X-Request-ID", "bad id; with spaces"))
                .getResponse().getHeader("X-Request-ID"));
    }

    @Test
    void readinessProbeIsPublic() throws Exception {
        assertThat(mvc.perform(get("/actuator/health/readiness")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("UP"));
    }

    @Test
    void prometheusEndpointExposesHttpMetrics_OBS1() throws Exception {
        assertThat(mvc.perform(get("/api/events/" + PATH_ID))).hasStatusOk();
        nextReceived();

        assertThat(mvc.perform(get("/actuator/prometheus")))
                .hasStatusOk()
                .bodyText()
                .contains("uri=\"/api/events/{eventId}\"")
                .doesNotContain(PATH_ID);
    }

    private static Map<?, ?> readPaths(String service) {
        try (Reader reader = Files.newBufferedReader(CONTRACTS.resolve(service + "-api.yaml"))) {
            Map<?, ?> contract = new Yaml().load(reader);
            return (Map<?, ?>) contract.get("paths");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void assertGeneratedRequestId(String responseId) throws InterruptedException {
        assertThat(UUID.fromString(responseId)).isNotNull();
        assertThat(nextReceived().headers().get("X-Request-ID")).containsExactly(responseId);
    }

    // Roles are tried lowest first, so the first one admitted is the lowest the access table allows
    private static String firstAdmittedRole(String method, String template) {
        return Optional.of(template)
                .filter(path -> path.startsWith("/api/organizer/"))
                .map(path -> "ORGANIZER")
                .or(() -> Optional.of(method + " " + template)
                        .filter(PUBLIC_OPERATIONS::contains)
                        .map(operation -> ANONYMOUS))
                .orElse("ATTENDEE");
    }

    private static MockHttpServletRequestBuilder operation(String method, String path, String role) {
        MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(method), path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}");
        Optional.of(role)
                .filter(signedIn -> !signedIn.equals(ANONYMOUS))
                .ifPresent(signedIn -> builder.header("Authorization", "Bearer " + validToken(signedIn)));
        return builder;
    }

    private static String validToken(String role) {
        return sign(TestKeys.PAIR, claims(ISSUER, role, NAME, Instant.now().plusSeconds(3600)));
    }

    private static JwtClaimsSet.Builder claims(String issuer, String role, String name, Instant expiresAt) {
        return JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(AUDIENCE))
                .subject(USER_ID.toString())
                .claim("email", "organizer@example.com")
                .claim("name", name)
                .claim("role", role)
                .issuedAt(expiresAt.minusSeconds(7200))
                .expiresAt(expiresAt);
    }

    // Signs the way identity does: RS256 with the private key
    private static String sign(KeyPair keys, JwtClaimsSet.Builder claims) {
        NimbusJwtEncoder encoder = NimbusJwtEncoder
                .withKeyPair((RSAPublicKey) keys.getPublic(), (RSAPrivateKey) keys.getPrivate())
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private static String hs256(byte[] secret, JwtClaimsSet claims) {
        NimbusJwtEncoder encoder = NimbusJwtEncoder.withSecretKey(new SecretKeySpec(secret, "HmacSHA256")).build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    // header.payload. with an empty signature, which no encoder will produce
    private static String unsigned(JwtClaimsSet claims) {
        Base64.Encoder base64Url = Base64.getUrlEncoder().withoutPadding();
        String header = base64Url.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload = base64Url.encodeToString(JSON.writeValueAsBytes(claimsAsJson(claims)));
        return header + "." + payload + ".";
    }

    private static Map<String, Object> claimsAsJson(JwtClaimsSet claims) {
        Map<String, Object> json = new LinkedHashMap<>(claims.getClaims());
        json.put("iat", claims.getIssuedAt().getEpochSecond());
        json.put("exp", claims.getExpiresAt().getEpochSecond());
        return json;
    }

    private static Received nextReceived() throws InterruptedException {
        Received next = received.poll(5, TimeUnit.SECONDS);
        assertThat(next).as("request reached a downstream service").isNotNull();
        return next;
    }

    private static String url(HttpServer server) {
        return "http://localhost:" + server.getAddress().getPort();
    }

    // A stand-in service: records what the gateway sent and answers {"service": name}, 201 for POST.
    private static HttpServer downstream(String name) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                exchange.getRequestBody().readAllBytes();
                received.add(new Received(name, exchange.getRequestURI().toString(), exchange.getRequestHeaders()));
                byte[] body = ("{\"service\":\"" + name + "\"}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                int status = DOWNSTREAM_STATUS.getOrDefault(exchange.getRequestMethod(), 200);
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private record Received(String service, String uri, Headers headers) {
    }
}
