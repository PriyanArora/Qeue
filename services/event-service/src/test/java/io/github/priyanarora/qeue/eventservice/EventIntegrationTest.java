package io.github.priyanarora.qeue.eventservice;

import io.github.priyanarora.qeue.eventservice.event.Event;
import io.github.priyanarora.qeue.eventservice.event.EventLifecycleService;
import io.github.priyanarora.qeue.eventservice.event.EventRepository;
import io.github.priyanarora.qeue.eventservice.outbox.EventMessage;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxMessage;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxPublisher;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxRepository;
import io.github.priyanarora.qeue.eventservice.outbox.OutboxStatus;
import io.github.priyanarora.qeue.eventservice.setup.EventSetupService;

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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.allOf;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.messageHasKey;
import static com.atlassian.oai.validator.whitelist.rule.WhitelistRules.responseStatusIs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** One fixture for every event integration test, so Spring builds one cached context. */
@SpringBootTest
@Import({TestcontainersConfiguration.class, EventIntegrationTest.ContractCheck.class})
@AutoConfigureMockMvc
@AutoConfigureMetrics
public abstract class EventIntegrationTest {
    protected static final UUID ORGANIZER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    protected static final Map<String, Object> SURVEY_QUESTION = Map.of(
            "questionText", "How was it?", "questionType", "RATING_1_TO_5", "required", true, "sortOrder", 1);
    private static final String PATH_MISSING = "validation.request.path.missing";
    private static final String METHOD_NOT_ALLOWED = "validation.request.operation.notAllowed";
    private static final String ACTUATOR = "/actuator/";
    // Any GET operation works here because every operation shares the same default Problem response
    private static final String PROBLEM_OPERATION = "/api/events";
    // Tests send bad requests on purpose, so only the request's path and method are checked
    private static final OpenApiInteractionValidator CONTRACT = OpenApiInteractionValidator
            .createForSpecificationUrl("../../contracts/openapi/event-api.yaml")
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
            return builder -> builder.alwaysExpect(openApi().isValid(CONTRACT));
        }
    }

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected EventOutboxRepository outboxRepository;

    @Autowired
    protected EventOutboxPublisher outboxPublisher;

    @Autowired
    protected EventRepository eventRepository;

    @MockitoBean
    protected RabbitTemplate rabbitTemplate;

    @Autowired
    protected EventLifecycleService eventService;

    @Autowired
    protected EventSetupService setupService;

    @Autowired
    protected TransactionTemplate transactionTemplate;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    protected HttpHeaders organizerHeaders() {
        return organizerHeaders(ORGANIZER_ID);
    }

    protected HttpHeaders organizerHeaders(UUID organizerId) {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-User-Id", organizerId.toString());
        headers.add("X-User-Email", organizerId + "@example.com");
        headers.add("X-User-Name", "Organizer");
        headers.add("X-User-Role", "ORGANIZER");
        return headers;
    }

    protected String eventRequest(String title, int capacity) throws Exception {
        return eventRequest(title, capacity, Instant.now().plusSeconds(86400), Instant.now().plusSeconds(90000));
    }

    protected String eventRequest(String title, int capacity, Instant startsAt, Instant endsAt) throws Exception {
        return objectMapper.writeValueAsString(Map.ofEntries(
                Map.entry("title", title),
                Map.entry("description", "A useful event for integration testing."),
                Map.entry("eventFormat", "IN_PERSON"),
                Map.entry("category", "Testing"),
                Map.entry("bannerImageUrl", ""),
                Map.entry("venueName", "Test Hall"),
                Map.entry("venueCity", "Springfield"),
                Map.entry("venueAddress", "1 Test Way"),
                Map.entry("timezone", "UTC"),
                Map.entry("startsAt", startsAt),
                Map.entry("endsAt", endsAt),
                Map.entry("capacity", capacity)
        ));
    }

    /** A draft event as the create response returned it. */
    protected record DraftEvent(UUID id, Instant startsAt, Instant endsAt, String createdAt, String updatedAt) {
    }

    protected DraftEvent createDraftEvent(String title, int capacity) throws Exception {
        JsonNode created = objectMapper.readTree(assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(title, capacity))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString());
        return new DraftEvent(
                UUID.fromString(created.get("id").asText()),
                Instant.parse(created.get("startsAt").asText()),
                Instant.parse(created.get("endsAt").asText()),
                created.get("createdAt").asText(),
                created.get("updatedAt").asText());
    }

    // The API only accepts future times, so tests move an event into the past directly.
    protected void moveEventTimes(UUID eventId, Instant startsAt, Instant endsAt) {
        Event event = eventRepository.findById(eventId).orElseThrow();
        event.setStartsAt(startsAt);
        event.setEndsAt(endsAt);
        eventRepository.save(event);
    }

    protected static EventOutboxMessage outboxRow(String payload) {
        EventOutboxMessage row = new EventOutboxMessage();
        row.setAggregateId(UUID.randomUUID());
        row.setEventType("EventPublished");
        row.setRoutingKey(EventMessage.EVENT_PUBLISHED.routingKey());
        row.setPayloadJson(payload);
        row.setStatus(OutboxStatus.PENDING);
        return row;
    }

    protected Optional<EventOutboxMessage> outboxMessage(UUID aggregateId, String eventType) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getAggregateId().equals(aggregateId) && row.getEventType().equals(eventType))
                .findFirst();
    }

    protected OutboxStatus rowStatus(UUID aggregateId, String eventType) {
        return outboxMessage(aggregateId, eventType).orElseThrow().getStatus();
    }

    /** A valid request body for the event ("") or one of its setup resources, and publish and cancel take none. */
    protected String setupBody(String resource, Instant eventStart) throws Exception {
        Map<String, Callable<String>> bodies = Map.of(
                "", () -> eventRequest("Changed", 25),
                "publish", () -> "",
                "cancel", () -> "",
                "registration-questions", () -> questionRequest(true),
                "registration-types", () -> objectMapper.writeValueAsString(Map.of(
                        "name", "Student", "description", "Student attendee",
                        "capacity", 10, "active", true, "sortOrder", 1)),
                "speakers", () -> objectMapper.writeValueAsString(Map.of(
                        "name", "Changed", "title", "Speaker", "organization", "Testing", "bio", "Test speaker")),
                "sessions", () -> sessionRequest("Changed", eventStart),
                "surveys", () -> objectMapper.writeValueAsString(Map.of(
                        "title", "Feedback", "questions", List.of(SURVEY_QUESTION))));
        return Optional.ofNullable(bodies.get(resource))
                .orElseThrow(() -> new IllegalArgumentException("No setup body for resource " + resource))
                .call();
    }

    protected void publish(UUID eventId) throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk();
    }

    protected String questionRequest(boolean required) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "questionText", "Dietary restrictions?",
                "questionType", "TEXT",
                "required", required,
                "sortOrder", 1,
                "active", true
        ));
    }

    protected String createQuestion(UUID eventId, boolean required) throws Exception {
        String response = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-questions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest(required))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    protected JsonNode createSurvey(UUID eventId) throws Exception {
        String response = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/surveys", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Feedback",
                                "questions", List.of(SURVEY_QUESTION)
                        )))))
                .hasStatus(HttpStatus.CREATED)
                .satisfies(result -> assertThat(result).bodyJson()
                        .doesNotHavePath("$.status"))
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    protected String createSpeaker(UUID eventId, String name) throws Exception {
        String response = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/speakers", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "title", "Speaker",
                                "organization", "Testing",
                                "bio", "Test speaker"
                        )))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    protected String createSession(UUID eventId, Instant eventStart, String speakerId) throws Exception {
        String response = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Opening Session", eventStart, speakerId))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    protected String sessionRequest(String title, Instant eventStart, String... speakerIds) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "title", title,
                "description", "Kickoff",
                "startsAt", eventStart.plusSeconds(600),
                "endsAt", eventStart.plusSeconds(1800),
                "roomName", "Main room",
                "capacity", 20,
                "status", "PUBLISHED",
                "speakerIds", List.of(speakerIds)
        ));
    }

    /** Every public event as the paged list returns it, read page by page. */
    protected List<JsonNode> publicEvents() throws Exception {
        List<JsonNode> events = new ArrayList<>();
        int totalPages = 1;

        for (int page = 0; page < totalPages; page++) {
            String body = mvc.perform(get("/api/events").param("page", String.valueOf(page)).param("size", "100"))
                    .getResponse().getContentAsString();
            JsonNode response = objectMapper.readTree(body);
            response.get("content").forEach(events::add);
            totalPages = response.get("page").get("totalPages").asInt();
        }

        return events;
    }

    /** The titles of every public event. */
    protected List<String> publicEventTitles() throws Exception {
        return publicEvents().stream().map(event -> event.get("title").asText()).toList();
    }

    protected LockRaces lockRaces() {
        return new LockRaces(transactionTemplate, jdbcTemplate);
    }

    /** Checks a response that has no operation of its own, such as a 405 or a 500, against default. */
    protected static void assertMatchesDefaultProblem(MockHttpServletResponse response) {
        ValidationReport report = CONTRACT.validateResponse(PROBLEM_OPERATION, Request.Method.GET,
                MockMvcResponse.of(response));
        assertThat(report.getMessages()).isEmpty();
    }
}
