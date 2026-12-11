package io.github.priyanarora.qeue.registrationservice;

import io.github.priyanarora.qeue.registrationservice.analytics.AnalyticsRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventoryConsumer;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationQuestionInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.SurveyQuestionInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxMessage;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxPublisher;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxRepository;
import io.github.priyanarora.qeue.registrationservice.registration.Attendee;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRepository;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRequestDTO;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationService;
import io.github.priyanarora.qeue.registrationservice.registration.TicketCodes;
import io.github.priyanarora.qeue.registrationservice.ticket.TicketService;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.mockmvc.MockMvcResponse;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import com.atlassian.oai.validator.whitelist.ValidationErrorsWhitelist;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.allOf;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.messageHasKey;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.responseStatusIs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** One fixture for every registration integration test, so Spring builds one cached context. */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureMetrics
@Import({TestcontainersConfiguration.class, RegistrationIntegrationTest.ContractCheck.class})
public abstract class RegistrationIntegrationTest {
    protected static final UUID ATTENDEE_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1");
    protected static final String ATTENDEE_EMAIL = "attendee@example.com";
    protected static final String ATTENDEE_NAME = "Zoë 李";
    private static final String PATH_MISSING = "validation.request.path.missing";
    private static final String METHOD_NOT_ALLOWED = "validation.request.operation.notAllowed";
    private static final String ACTUATOR = "/actuator/";
    // Any GET operation works here because every operation shares the same default Problem response
    private static final String PROBLEM_OPERATION = "/api/me/registrations";
    // Tests send bad requests on purpose, so only the request's path and method are checked
    private static final OpenApiInteractionValidator CONTRACT = OpenApiInteractionValidator
            .createForSpecificationUrl("../../contracts/openapi/registration-api.yaml")
            .withLevelResolver(LevelResolver.create()
                    .withLevel("validation.request", ValidationReport.Level.IGNORE)
                    .withLevel(PATH_MISSING, ValidationReport.Level.ERROR)
                    .withLevel(METHOD_NOT_ALLOWED, ValidationReport.Level.ERROR)
                    .build())
            .withWhitelist(ValidationErrorsWhitelist.create()
                    .withRule("A 405 has no operation, so its body is checked against default",
                            allOf(messageHasKey(METHOD_NOT_ALLOWED), responseStatusIs(405)))
                    .withRule("Actuator is not part of the API contract",
                            allOf(messageHasKey(PATH_MISSING),
                                    (message, operation, request, response) -> request.getPath().startsWith(ACTUATOR))))
            .build();

    /** Checks every MockMvc response against the contract. */
    @TestConfiguration(proxyBeanMethods = false)
    static class ContractCheck {
        @Bean
        MockMvcBuilderCustomizer matchesContract() {
            ResultMatcher matchesContract = openApi().isValid(CONTRACT);
            // A streamed response has no body until its async dispatch, so that dispatch is the one checked
            return builder -> builder.alwaysExpect(result -> {
                if (!result.getRequest().isAsyncStarted()) {
                    matchesContract.match(result);
                }
            });
        }
    }

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected EventInventoryRepository inventoryRepository;

    @Autowired
    protected RegistrationRepository registrationRepository;

    @Autowired
    protected AnalyticsRepository analyticsRepository;

    @Autowired
    protected RegistrationOutboxRepository outboxRepository;

    @Autowired
    protected RegistrationTypeInventoryRepository typeInventoryRepository;

    @Autowired
    protected RegistrationQuestionInventoryRepository questionInventoryRepository;

    @Autowired
    protected SurveyQuestionInventoryRepository surveyQuestionInventoryRepository;

    @Autowired
    protected RegistrationService registrationService;

    @Autowired
    protected TicketService ticketService;

    @Autowired
    protected EventInventoryConsumer eventInventoryConsumer;

    @Autowired
    protected RegistrationOutboxPublisher outboxPublisher;

    @Autowired
    protected TicketCodes ticketCodes;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected TransactionTemplate transactionTemplate;

    @MockitoBean
    protected RabbitTemplate rabbitTemplate;

    protected LockRaces lockRaces() {
        return new LockRaces(transactionTemplate, jdbcTemplate);
    }

    protected String readTicketCode(UUID registrationId, UUID attendeeId, String email) throws Exception {
        String response = assertThat(mvc.perform(get("/api/me/registrations/{registrationId}/ticket", registrationId)
                        .headers(attendeeHeaders(attendeeId, email))))
                .hasStatusOk()
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("ticketCode").asText();
    }

    protected MvcTestResult cancelAsAttendee(UUID registrationId, UUID attendeeId, String email) {
        return mvc.perform(post("/api/registrations/{registrationId}/cancel", registrationId)
                .headers(attendeeHeaders(attendeeId, email)));
    }

    protected MvcTestResult checkIn(UUID organizerId, UUID eventId, String ticketCode) {
        return mvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                .headers(organizerHeaders(organizerId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("ticketCode", ticketCode))));
    }

    protected void endEvent(UUID eventId) {
        jdbcTemplate.update("update event_inventory set starts_at = now() - interval '3 hours', "
                + "ends_at = now() - interval '1 hour' where event_id = ?", eventId);
    }

    protected void lockEvent(UUID eventId) {
        jdbcTemplate.queryForList("select event_id from event_inventory where event_id = ? for update", eventId);
    }

    protected Optional<RegistrationOutboxMessage> outboxMessage(UUID aggregateId, String eventType) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getAggregateId().equals(aggregateId) && row.getEventType().equals(eventType))
                .findFirst();
    }

    protected long outboxRows(UUID aggregateId, String eventType) {
        return outboxRepository.findAll().stream()
                .filter(message -> message.getAggregateId().equals(aggregateId) && message.getEventType()
                        .equals(eventType))
                .count();
    }

    protected boolean tryRegister(UUID eventId, UUID attendeeId, String email, String idempotencyKey,
            UUID registrationTypeId) {
        try {
            registrationService.register(eventId, new Attendee(attendeeId, email, email),
                    new RegistrationRequestDTO(idempotencyKey, registrationTypeId, List.of()));
            return true;
        } catch (ResponseStatusException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            return false;
        }
    }

    protected HttpHeaders attendeeHeaders(UUID attendeeId, String attendeeEmail) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-User-Id", attendeeId.toString());
        headers.add("X-User-Email", attendeeEmail);
        headers.add("X-User-Name", URLEncoder.encode(ATTENDEE_NAME, StandardCharsets.UTF_8));
        headers.add("X-User-Role", "ATTENDEE");
        return headers;
    }

    protected HttpHeaders organizerHeaders(UUID organizerId) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-User-Id", organizerId.toString());
        headers.add("X-User-Email", organizerId + "@example.com");
        headers.add("X-User-Name", "Organizer");
        headers.add("X-User-Role", "ORGANIZER");
        return headers;
    }

    protected String registrationRequest(String idempotencyKey) throws Exception {
        return objectMapper.writeValueAsString(Map.of("idempotencyKey", idempotencyKey));
    }

    protected String eventMessage(String eventType, UUID eventId, String title, int capacity) throws Exception {
        return eventMessage(eventType, eventId, title, capacity, Map.of());
    }

    protected String eventMessage(
            String eventType,
            UUID eventId,
            String title,
            int capacity,
            Map<String, Object> extra) throws Exception {
        Map<String, Object> message = new HashMap<>(Map.of(
                "eventType", eventType,
                "eventId", eventId,
                "organizerId", UUID.randomUUID(),
                "title", title,
                "startsAt", Instant.now().plusSeconds(86400),
                "endsAt", Instant.now().plusSeconds(93600),
                "venueName", "Test Hall",
                "timezone", "UTC",
                "capacity", capacity
        ));
        message.put("registrationTypes", List.of());
        message.put("registrationQuestions", List.of());
        message.putAll(extra);
        return objectMapper.writeValueAsString(message);
    }

    protected static Map<String, Object> textQuestion(UUID questionId, boolean required) {
        return Map.of("questionId", questionId, "required", required, "questionType", "TEXT");
    }

    /** An EventCancelled carries only its type and the event id. */
    protected String cancelledMessage(UUID eventId) throws Exception {
        return objectMapper.writeValueAsString(Map.of("eventType", "EventCancelled", "eventId", eventId));
    }

    protected String surveyMessage(UUID eventId, UUID surveyId, List<Map<String, Object>> questions) throws Exception {
        return objectMapper.writeValueAsString(Map.of("eventType", "SurveyPublished", "eventId", eventId, "surveyId",
                surveyId, "questions", questions));
    }

    protected Map<String, Object> surveyQuestion(UUID questionId, boolean required, String questionType) {
        return Map.of("questionId", questionId, "required", required, "questionType", questionType);
    }

    protected static void assertBadRequest(MvcTestResult result, String detail) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.detail").isEqualTo(detail);
    }

    protected UUID registerAndReadId(UUID eventId, UUID attendeeId, String email,
            String idempotencyKey) throws Exception {
        MvcTestResult result = register(eventId, attendeeId, email, idempotencyKey, List.of());
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("registrationId")
                .asText());
    }

    protected MvcTestResult register(UUID eventId, UUID attendeeId, String email, String idempotencyKey,
            List<Map<String, Object>> answers) {
        return mvc.perform(post("/api/events/{eventId}/registrations", eventId)
                .headers(attendeeHeaders(attendeeId, email))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("idempotencyKey", idempotencyKey, "answers",
                        answers))));
    }

    protected EventInventory inventory(UUID eventId, UUID organizerId, int capacity, int confirmedCount,
            EventStatus status) {
        EventInventory inventory = new EventInventory();
        inventory.setEventId(eventId);
        inventory.setTitle("Inventory " + eventId);
        inventory.setOrganizerId(organizerId);
        inventory.setStartsAt(Instant.now().plusSeconds(86400));
        inventory.setEndsAt(Instant.now().plusSeconds(93600));
        inventory.setVenueName("Test Hall");
        inventory.setTimezone("UTC");
        inventory.setCapacity(capacity);
        inventory.setEventStatus(status);
        IntStream.range(0, confirmedCount).forEach(seat -> inventory.takeSeat());
        return inventory;
    }

    protected Registration registration(UUID eventId, UUID attendeeId, String idempotencyKey) {
        String email = attendeeId + "@example.com";
        return registration(eventId, new Attendee(attendeeId, email, email), idempotencyKey, Optional.empty());
    }

    protected Registration registration(UUID eventId, Attendee attendee, String idempotencyKey,
            Optional<RegistrationTypeInventory> type) {
        return Registration.confirm(eventId, attendee, type, idempotencyKey, ticketCodes, Instant.now());
    }

    protected RegistrationTypeInventory typeInventory(UUID eventId, UUID typeId, String name, int capacity) {
        RegistrationTypeInventory inventory = new RegistrationTypeInventory();
        inventory.setRegistrationTypeId(typeId);
        inventory.setEventId(eventId);
        inventory.setName(name);
        inventory.setCapacity(capacity);
        inventory.setActive(true);
        return inventory;
    }

    /** Checks a response that has no operation of its own, such as a 405 or a 500, against default. */
    protected static void assertMatchesDefaultProblem(MockHttpServletResponse response) {
        ValidationReport report = CONTRACT.validateResponse(PROBLEM_OPERATION, Request.Method.GET,
                MockMvcResponse.of(response));
        assertThat(report.getMessages()).isEmpty();
    }
}
