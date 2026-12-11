package io.github.priyanarora.qeue.eventservice;

import io.github.priyanarora.qeue.eventservice.event.Event;
import io.github.priyanarora.qeue.eventservice.event.EventLifecycleService;
import io.github.priyanarora.qeue.eventservice.event.EventRepository;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxMessage;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxPublisher;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxRepository;
import io.github.priyanarora.qeue.eventservice.outbox.OutboxStatus;
import io.github.priyanarora.qeue.eventservice.setup.EventSetupService;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static io.github.priyanarora.qeue.eventservice.config.EventRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** One fixture for every event integration test, so Spring builds one cached context. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
public abstract class EventIntegrationTest {
    protected static final UUID ORGANIZER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    protected static final Map<String, Object> SURVEY_QUESTION = Map.of(
            "questionText", "How was it?", "questionType", "RATING_1_TO_5", "required", true, "sortOrder", 1);
    // Security: the gateway checks the bearer token and services trust the X-User-* headers it forwards.
    protected static final ResultMatcher MATCHES_CONTRACT = openApi().isValid(OpenApiInteractionValidator
            .createForSpecificationUrl("../../contracts/openapi/event-api.yaml")
            .withLevelResolver(LevelResolver.create()
                    .withLevel("validation.request.security", ValidationReport.Level.IGNORE)
                    .build())
            .build());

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
                Map.entry("startsAt", Instant.now().plusSeconds(86400)),
                Map.entry("endsAt", Instant.now().plusSeconds(90000)),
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
                .matches(MATCHES_CONTRACT)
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
        row.setRoutingKey(EVENT_PUBLISHED_ROUTING_KEY);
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
                .hasStatusOk()
                .matches(MATCHES_CONTRACT);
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
                .matches(MATCHES_CONTRACT)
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
                .matches(MATCHES_CONTRACT)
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
                .matches(MATCHES_CONTRACT)
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    protected String createSession(UUID eventId, Instant eventStart, String speakerId) throws Exception {
        String response = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Opening Session", eventStart, speakerId))))
                .hasStatus(HttpStatus.CREATED)
                .matches(MATCHES_CONTRACT)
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

    protected LockRaces lockRaces() {
        return new LockRaces(transactionTemplate, jdbcTemplate);
    }
}
