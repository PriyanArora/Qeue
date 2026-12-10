package io.github.priyanarora.qeue.eventservice;

import io.github.priyanarora.qeue.eventservice.event.Event;
import io.github.priyanarora.qeue.eventservice.event.EventLifecycleService;
import io.github.priyanarora.qeue.eventservice.event.EventRepository;
import io.github.priyanarora.qeue.eventservice.event.EventStatus;
import io.github.priyanarora.qeue.eventservice.event.QuestionType;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxMessage;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxPublisher;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxRepository;
import io.github.priyanarora.qeue.eventservice.outbox.OutboxStatus;
import io.github.priyanarora.qeue.eventservice.setup.EventSetupService;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationQuestionRequestDTO;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.ConnectException;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static org.hamcrest.Matchers.hasItem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class EventControllerIntegrationTests {
    private static final UUID ORGANIZER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    private static final Map<String, Object> SURVEY_QUESTION = Map.of(
            "questionText", "How was it?", "questionType", "RATING_1_TO_5", "required", true, "sortOrder", 1);
    // Security: the gateway checks the bearer token and services trust the X-User-* headers it forwards.
    private static final ResultMatcher MATCHES_CONTRACT = openApi().isValid(OpenApiInteractionValidator
            .createForSpecificationUrl("../../contracts/openapi/event-api.yaml")
            .withLevelResolver(LevelResolver.create()
                    .withLevel("validation.request.security", ValidationReport.Level.IGNORE)
                    .build())
            .build());

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EventOutboxRepository outboxRepository;

    @Autowired
    private EventOutboxPublisher outboxPublisher;

    @Autowired
    private EventRepository eventRepository;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private EventLifecycleService eventService;

    @Autowired
    private EventSetupService setupService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private HealthEndpointGroups healthGroups;

    @Test
    void createsValidDraftEvent() throws Exception {
        mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Valid Draft Event", 50)))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.title").value("Valid Draft Event"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.organizerId").doesNotExist());
    }

    @Test
    void publicEventResponsesHaveNoOrganizerId_AUTH20() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("No Organizer Id " + UUID.randomUUID(), 20)).get("id").asText());
        publish(eventId);

        mockMvc.perform(get("/api/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").isNotEmpty())
                .andExpect(jsonPath("$[*].organizerId").doesNotExist());

        mockMvc.perform(get("/api/events/{eventId}", eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eventId.toString()))
                .andExpect(jsonPath("$.organizerId").doesNotExist());
    }

    @Test
    void rejectsBlankTitle() throws Exception {
        mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("", 50)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.fields.title").value("Title is required"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\r", "\n", "\t", "\u0000", "\u0085"})
    void eventTitleRejectsControlCharacters_EVT1(String controlCharacter) throws Exception {
        mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Line" + controlCharacter + "break", 10)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.fields.title").value("Must be a single line without control characters"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"+02:00", "UTC+2", "GMT+2", "europe/london"})
    void rejectsFixedOffsetTimezone_EVT2(String timezone) throws Exception {
        Map<String, Object> body = new HashMap<>(objectMapper.readValue(eventRequest("Offset Event", 10), Map.class));
        body.put("timezone", timezone);

        mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.fields.timezone").value("Timezone must be an IANA time zone id"));
    }

    @Test
    void rejectsCapacityLessThanOne() throws Exception {
        mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Tiny Event", 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.capacity").value("Capacity must be at least 1"));
    }

    @ParameterizedTest
    @ValueSource(longs = {-86400, 0})
    void endBeforeStartIsReportedUnderEndsAt_ERR11(long endOffsetSeconds) throws Exception {
        Instant startsAt = Instant.now().plusSeconds(172800);
        Instant endsAt = startsAt.plusSeconds(endOffsetSeconds);

        mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.ofEntries(
                                Map.entry("title", "Invalid Time Event"),
                                Map.entry("description", "This event has an invalid time range."),
                                Map.entry("eventFormat", "IN_PERSON"),
                                Map.entry("category", "Testing"),
                                Map.entry("bannerImageUrl", ""),
                                Map.entry("venueName", "Test Hall"),
                                Map.entry("venueCity", "Springfield"),
                                Map.entry("venueAddress", "1 Test Way"),
                                Map.entry("timezone", "UTC"),
                                Map.entry("startsAt", startsAt),
                                Map.entry("endsAt", endsAt),
                                Map.entry("capacity", 10)
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.endsAt").value("End time must be after start time"));
    }

    @Test
    void organizerCanReadOwnDraftEvent() throws Exception {
        String title = "Organizer Draft Detail " + UUID.randomUUID();
        String response = mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(title, 30)))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        String eventId = objectMapper.readTree(response).get("id").asText();

        mockMvc.perform(get("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void publishesListsCancelsAndWritesOutboxMessages() throws Exception {
        String title = "Publish Flow " + UUID.randomUUID();
        String response = mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(title, 30)))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();

        String eventId = objectMapper.readTree(response).get("id").asText();

        mockMvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mockMvc.perform(get("/api/events"))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[*].title", hasItem(title)));

        assertThat(outboxMessage(UUID.fromString(eventId), "EventPublished")
                .orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);

        mockMvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/api/events"))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[*].title", not(hasItem(title))));

        assertThat(outboxMessage(UUID.fromString(eventId), "EventCancelled")
                .orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);
    }

    @Test
    void publisherSendsPendingOutboxMessageAndMarksItPublished() throws Exception {
        String title = "Rabbit Publish Flow " + UUID.randomUUID();
        String response = mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(title, 30)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID eventId = UUID.fromString(objectMapper.readTree(response).get("id").asText());

        mockMvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk());

        brokerReplies(BrokerReply.ACK);
        outboxPublisher.publishPending();

        assertThat(rowStatus(eventId, "EventPublished")).isEqualTo(OutboxStatus.PUBLISHED);
        verify(rabbitTemplate).convertAndSend(eq("qeue.events"), eq("event.published.v1"),
                eq(outboxMessage(eventId, "EventPublished").orElseThrow().getPayloadJson()),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void organizerCanConfigureQuestionsTypesSpeakersSessionsAndSurveys() throws Exception {
        String eventResponse = createDraftEvent("Setup Flow " + UUID.randomUUID(), 40);
        String eventId = objectMapper.readTree(eventResponse).get("id").asText();
        Instant eventStart = Instant.parse(objectMapper.readTree(eventResponse).get("startsAt").asText());

        mockMvc.perform(post("/api/organizer/events/{eventId}/registration-questions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "questionText", "Dietary restrictions?",
                                "questionType", "TEXT",
                                "required", true,
                                "sortOrder", 1,
                                "active", true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.required").value(true));

        mockMvc.perform(post("/api/organizer/events/{eventId}/registration-types", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Student",
                                "description", "Student attendee",
                                "capacity", 10,
                                "active", true,
                                "sortOrder", 1
                        ))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.name").value("Student"));

        String speakerResponse = mockMvc.perform(post("/api/organizer/events/{eventId}/speakers", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Ada Lovelace",
                                "title", "Speaker",
                                "organization", "Analytical Engines",
                                "bio", "Computing pioneer",
                                "photoUrl", ""
                        ))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.name").value("Ada Lovelace"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String speakerId = objectMapper.readTree(speakerResponse).get("id").asText();

        mockMvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Opening Session",
                                "description", "Kickoff",
                                "startsAt", eventStart.plusSeconds(600),
                                "endsAt", eventStart.plusSeconds(1800),
                                "roomName", "Main room",
                                "capacity", 30,
                                "status", "PUBLISHED",
                                "speakerIds", List.of(speakerId)
                        ))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.speakers[0].name").value("Ada Lovelace"));

        mockMvc.perform(post("/api/organizer/events/{eventId}/surveys", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Post-event feedback",
                                "questions", List.of(Map.of(
                                        "questionText", "How was it?",
                                        "questionType", "TEXT",
                                        "required", true,
                                        "sortOrder", 1
                                ))
                        ))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.questions[0].questionText").value("How was it?"));

        mockMvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT);

        mockMvc.perform(get("/api/events/{eventId}/registration-questions", eventId))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[0].questionText").value("Dietary restrictions?"));
        mockMvc.perform(get("/api/events/{eventId}/registration-types", eventId))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[0].name").value("Student"));
        mockMvc.perform(get("/api/events/{eventId}/sessions", eventId))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[0].title").value("Opening Session"));
        mockMvc.perform(get("/api/events/{eventId}/surveys/active", eventId))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.title").value("Post-event feedback"));
    }

    @Test
    void sessionEndBeforeStartIsReportedUnderEndsAt_ERR11() throws Exception {
        String eventResponse = createDraftEvent("Session Order " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(eventResponse).get("id").asText();
        Instant eventStart = Instant.parse(objectMapper.readTree(eventResponse).get("startsAt").asText());

        mockMvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Backwards Session",
                                "description", "Ends before it starts",
                                "startsAt", eventStart.plusSeconds(1800),
                                "endsAt", eventStart.plusSeconds(600),
                                "roomName", "Main room",
                                "capacity", 20,
                                "status", "PUBLISHED",
                                "speakerIds", List.of()
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.fields.endsAt").value("End time must be after start time"));
    }

    @Test
    void rejectsSessionOutsideEventTimeRange() throws Exception {
        String eventResponse = createDraftEvent("Session Validation " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(eventResponse).get("id").asText();
        Instant eventEnd = Instant.parse(objectMapper.readTree(eventResponse).get("endsAt").asText());

        mockMvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Late Session",
                                "description", "Outside event",
                                "startsAt", eventEnd.plusSeconds(600),
                                "endsAt", eventEnd.plusSeconds(1800),
                                "roomName", "Main room",
                                "capacity", 20,
                                "status", "PUBLISHED",
                                "speakerIds", List.of()
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Session must be inside event time range"));
    }

    @ParameterizedTest
    @EnumSource(value = BrokerReply.class, names = {"NACK", "RETURNED", "THROWS"})
    void unconfirmedRowStaysPendingAndHoldsBackLaterRowsUntilTheNextRun(BrokerReply reply) throws Exception {
        brokerReplies(BrokerReply.ACK);
        while (outboxPublisher.publishPending() > 0) {
            // drain rows left by other tests so this row is the next one sent
        }
        UUID unconfirmed = UUID.fromString(objectMapper.readTree(createDraftEvent("Unconfirmed " + UUID.randomUUID(), 30)).get("id").asText());
        UUID later = UUID.fromString(objectMapper.readTree(createDraftEvent("Later " + UUID.randomUUID(), 30)).get("id").asText());
        publish(unconfirmed);
        publish(later);

        brokerReplies(reply);
        outboxPublisher.publishPending();

        EventOutboxMessage row = outboxMessage(unconfirmed, "EventPublished").orElseThrow();
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.getPublishedAt()).isNull();
        assertThat(row.getRoutingKey()).isEqualTo("event.published.v1");
        assertThat(rowStatus(later, "EventPublished")).as("later row must not overtake").isEqualTo(OutboxStatus.PENDING);

        outboxPublisher.publishPending();

        assertThat(rowStatus(unconfirmed, "EventPublished")).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(rowStatus(later, "EventPublished")).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void cancellingDraftWritesNoOutboxRow() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Draft Cancel " + UUID.randomUUID(), 30)).get("id").asText());

        mockMvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(outboxMessage(eventId, "EventCancelled")).isEmpty();
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "PUT,    '',                           ''",
            "POST,   /publish,                     publish",
            "POST,   /cancel,                      cancel",
            "POST,   /registration-questions,      registration-questions",
            "PUT,    /registration-questions/{id}, registration-questions",
            "POST,   /registration-types,          registration-types",
            "PUT,    /registration-types/{id},     registration-types",
            "POST,   /speakers,                    speakers",
            "PUT,    /speakers/{id},               speakers",
            "DELETE, /speakers/{id},               speakers",
            "POST,   /sessions,                    sessions",
            "PUT,    /sessions/{id},               sessions",
            "DELETE, /sessions/{id},               sessions",
            "POST,   /surveys,                     surveys"
    })
    void anotherOrganizerCannotChangeTheEvent(HttpMethod method, String subPath, String resource) throws Exception {
        String title = "Owned " + UUID.randomUUID();
        String created = createDraftEvent(title, 20);
        String eventId = objectMapper.readTree(created).get("id").asText();

        mockMvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId, UUID.randomUUID())
                        .headers(organizerHeaders(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody(resource, Instant.parse(objectMapper.readTree(created).get("startsAt").asText()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Organizer does not own this event"));

        mockMvc.perform(get("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders()))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"publish", "cancel"})
    void eventCannotBeUpdatedOnceItLeavesDraft(String action) throws Exception {
        String title = "Left Draft " + UUID.randomUUID();
        String eventId = objectMapper.readTree(createDraftEvent(title, 20)).get("id").asText();
        mockMvc.perform(post("/api/organizer/events/{eventId}/" + action, eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Changed After " + action, 25)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only draft events can be updated"));

        mockMvc.perform(get("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders()))
                .andExpect(jsonPath("$.title").value(title))
                .andExpect(jsonPath("$.capacity").value(20));
    }

    @ParameterizedTest
    @ValueSource(strings = {"publish", "cancel"})
    void eventCanOnlyBePublishedFromDraft(String action) throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Republish " + UUID.randomUUID(), 20)).get("id").asText());
        mockMvc.perform(post("/api/organizer/events/{eventId}/" + action, eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk());
        EventStatus statusAfterAction = eventRepository.findById(eventId).orElseThrow().getStatus();

        mockMvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Only draft events can be published"));

        assertThat(eventRepository.findById(eventId).orElseThrow().getStatus()).isEqualTo(statusAfterAction);
        assertThat(outboxRepository.findAll()).filteredOn(row -> row.getAggregateId().equals(eventId)
                && row.getEventType().equals("EventPublished")).hasSize(action.equals("publish") ? 1 : 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/registration-questions", "/registration-types", "/speakers", "/sessions", "/surveys/active"})
    void draftEventIsHiddenFromPublicReads(String subPath) throws Exception {
        String eventId = objectMapper.readTree(createDraftEvent("Hidden Draft " + UUID.randomUUID(), 20)).get("id").asText();

        mockMvc.perform(get("/api/events/{eventId}" + subPath, eventId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Published event not found with id " + eventId));
    }

    @Test
    void sessionCannotUseAnotherEventsSpeaker() throws Exception {
        String created = createDraftEvent("Own Speakers " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(created).get("id").asText();
        String otherEventId = objectMapper.readTree(createDraftEvent("Other Speakers " + UUID.randomUUID(), 20)).get("id").asText();
        String foreignSpeakerId = createSpeaker(otherEventId, "Foreign Speaker");

        mockMvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Borrowed Speaker", Instant.parse(objectMapper.readTree(created).get("startsAt").asText()), foreignSpeakerId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Every session speaker must belong to the event"));

        mockMvc.perform(get("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders()))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"registration-questions", "registration-types", "sessions"})
    void removedSetupItemIsGoneFromThePublishedEvent(String resource) throws Exception {
        String created = createDraftEvent("Remove " + resource + " " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(created).get("id").asText();
        String itemResponse = mockMvc.perform(post("/api/organizer/events/{eventId}/" + resource, eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody(resource, Instant.parse(objectMapper.readTree(created).get("startsAt").asText()))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        String itemId = objectMapper.readTree(itemResponse).get("id").asText();

        // Questions and types are deactivated through their update (PUT); sessions are deleted.
        if (resource.equals("sessions")) {
            mockMvc.perform(delete("/api/organizer/events/{eventId}/sessions/{itemId}", eventId, itemId)
                            .headers(organizerHeaders()))
                    .andExpect(status().isNoContent())
                    .andExpect(MATCHES_CONTRACT);
        } else {
            ObjectNode inactive = (ObjectNode) objectMapper.readTree(
                    setupBody(resource, Instant.parse(objectMapper.readTree(created).get("startsAt").asText())));
            inactive.put("active", false);
            mockMvc.perform(put("/api/organizer/events/{eventId}/" + resource + "/{itemId}", eventId, itemId)
                            .headers(organizerHeaders())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(inactive)))
                    .andExpect(status().isOk())
                    .andExpect(MATCHES_CONTRACT);
        }
        publish(UUID.fromString(eventId));

        mockMvc.perform(get("/api/events/{eventId}/" + resource, eventId))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void updatingSessionThatKeepsItsSpeakerSucceeds() throws Exception {
        String eventResponse = createDraftEvent("Session Update " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(eventResponse).get("id").asText();
        Instant eventStart = Instant.parse(objectMapper.readTree(eventResponse).get("startsAt").asText());
        String speakerId = createSpeaker(eventId, "Grace Hopper");
        String sessionId = createSession(eventId, eventStart, speakerId);

        mockMvc.perform(put("/api/organizer/events/{eventId}/sessions/{sessionId}", eventId, sessionId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Renamed Session", eventStart, speakerId)))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.title").value("Renamed Session"))
                .andExpect(jsonPath("$.speakers.length()").value(1))
                .andExpect(jsonPath("$.speakers[0].name").value("Grace Hopper"));
    }

    @Test
    void deletingSpeakerAssignedToSessionRemovesItFromTheSession() throws Exception {
        String eventResponse = createDraftEvent("Speaker Delete " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(eventResponse).get("id").asText();
        Instant eventStart = Instant.parse(objectMapper.readTree(eventResponse).get("startsAt").asText());
        String speakerId = createSpeaker(eventId, "Alan Turing");
        createSession(eventId, eventStart, speakerId);

        mockMvc.perform(delete("/api/organizer/events/{eventId}/speakers/{speakerId}", eventId, speakerId)
                        .headers(organizerHeaders()))
                .andExpect(status().isNoContent())
                .andExpect(MATCHES_CONTRACT);

        mockMvc.perform(get("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[0].speakers.length()").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"registration-types", "registration-questions"})
    void rejectsSetupItemWithoutActiveFlag(String setupPath) throws Exception {
        String eventId = objectMapper.readTree(createDraftEvent("Missing Active " + UUID.randomUUID(), 20)).get("id").asText();
        Map<String, Object> body = setupPath.equals("registration-types")
                ? Map.of("name", "Student", "description", "Student attendee", "capacity", 10, "sortOrder", 1)
                : Map.of("questionText", "Dietary restrictions?", "questionType", "TEXT", "required", true, "sortOrder", 1);

        mockMvc.perform(post("/api/organizer/events/{eventId}/" + setupPath, eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.active").value("Active is required"));
    }

    @Test
    void organizerRouteWithoutUserHeadersIsUnauthorizedProblem() throws Exception {
        mockMvc.perform(get("/api/organizer/events"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.instance").value("/api/organizer/events"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "organizer"})
    void unknownRoleHeaderIsUnauthorized_AUTH10(String role) throws Exception {
        mockMvc.perform(get("/api/organizer/events")
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Email", "caller@example.com")
                        .header("X-User-Name", "Caller")
                        .header("X-User-Role", role))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Sign-in is required"));
    }

    @Test
    void badEventIdIsBadRequest() throws Exception {
        mockMvc.perform(get("/api/events/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void wrongMethodIsMethodNotAllowed() throws Exception {
        mockMvc.perform(delete("/api/events"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void unknownSpeakerDetailNamesWhatIsMissing() throws Exception {
        String eventId = objectMapper.readTree(createDraftEvent("Missing Speaker " + UUID.randomUUID(), 20)).get("id").asText();

        mockMvc.perform(delete("/api/organizer/events/{eventId}/speakers/{speakerId}", eventId, UUID.randomUUID())
                        .headers(organizerHeaders()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Speaker not found"));
    }

    @Test
    void updatingDraftSavesChangesAndRefreshesUpdatedAt() throws Exception {
        String created = createDraftEvent("Before Update " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(created).get("id").asText();
        String createdUpdatedAt = objectMapper.readTree(created).get("updatedAt").asText();

        mockMvc.perform(put("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("After Update", 25)))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.title").value("After Update"))
                .andExpect(jsonPath("$.capacity").value(25))
                .andExpect(jsonPath("$.createdAt").value(objectMapper.readTree(created).get("createdAt").asText()))
                .andExpect(jsonPath("$.updatedAt").value(not(createdUpdatedAt)));
    }

    @Test
    void eventPublishedCarriesActiveQuestionsAndAnnouncesDraftActiveSurveyAfterIt() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Published Setup " + UUID.randomUUID(), 20)).get("id").asText());
        String questionId = createQuestion(eventId, true);
        JsonNode survey = createSurvey(eventId);

        publish(eventId);

        EventOutboxMessage eventPublished = outboxMessage(eventId, "EventPublished").orElseThrow();
        assertThat(objectMapper.readTree(eventPublished.getPayloadJson()).get("registrationQuestions"))
                .isEqualTo(objectMapper.readTree("[{\"questionId\":\"" + questionId + "\",\"required\":true}]"));
        EventOutboxMessage surveyPublished = outboxMessage(eventId, "SurveyPublished").orElseThrow();
        assertThat(surveyPublished.getRoutingKey()).isEqualTo("survey.published.v1");
        JsonNode surveyPayload = objectMapper.readTree(surveyPublished.getPayloadJson());
        assertThat(surveyPayload.get("surveyId").asText()).isEqualTo(survey.get("id").asText());
        assertThat(surveyPayload.get("questions")).isEqualTo(objectMapper.readTree(
                "[{\"questionId\":\"" + survey.at("/questions/0/id").asText() + "\",\"required\":true,\"questionType\":\"RATING_1_TO_5\"}]"));
        assertThat(surveyPublished.getCreatedAt()).isAfter(eventPublished.getCreatedAt());
    }

    // registration-service parses these exact fields (EventInventoryMessage there), so a rename here must fail a test, not a deployment.
    @Test
    void eventMessagesCarryExactlyTheFieldsRegistrationServiceParses() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Message Shape " + UUID.randomUUID(), 20)).get("id").asText());
        mockMvc.perform(post("/api/organizer/events/{eventId}/registration-types", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody("registration-types", Instant.now())))
                .andExpect(status().isCreated());
        createQuestion(eventId, true);
        publish(eventId);
        mockMvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId).headers(organizerHeaders()))
                .andExpect(status().isOk());

        for (String eventType : List.of("EventPublished", "EventCancelled")) {
            JsonNode payload = objectMapper.readTree(outboxMessage(eventId, eventType).orElseThrow().getPayloadJson());
            assertThat(payload.propertyNames()).containsExactlyInAnyOrder("eventType", "eventId", "organizerId", "title", "startsAt",
                    "capacity", "venueName", "timezone", "registrationTypes", "registrationQuestions");
            assertThat(payload.get("eventType").asText()).isEqualTo(eventType);
            assertThat(payload.get("capacity").isInt()).isTrue();
            assertThat(Instant.parse(payload.get("startsAt").asText())).isNotNull();
        }
        JsonNode published = objectMapper.readTree(outboxMessage(eventId, "EventPublished").orElseThrow().getPayloadJson());
        assertThat(published.at("/registrationTypes/0").propertyNames()).containsExactlyInAnyOrder("registrationTypeId", "name", "capacity");
        assertThat(published.at("/registrationQuestions/0").propertyNames()).containsExactlyInAnyOrder("questionId", "required");
    }

    @Test
    void activeSurveyCreatedAfterPublishWritesSurveyPublished() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Late Survey " + UUID.randomUUID(), 20)).get("id").asText());
        publish(eventId);
        assertThat(outboxMessage(eventId, "SurveyPublished")).isEmpty();

        String surveyId = createSurvey(eventId).get("id").asText();

        EventOutboxMessage row = outboxMessage(eventId, "SurveyPublished").orElseThrow();
        assertThat(objectMapper.readTree(row.getPayloadJson()).get("eventId").asText()).isEqualTo(eventId.toString());
        assertThat(objectMapper.readTree(row.getPayloadJson()).get("surveyId").asText()).isEqualTo(surveyId);
        assertThat(objectMapper.readTree(row.getPayloadJson()).at("/questions/0/questionType").asText()).isEqualTo("RATING_1_TO_5");
    }

    @Test
    void registrationQuestionsAreFrozenAfterPublish() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Frozen Questions " + UUID.randomUUID(), 20)).get("id").asText());
        String questionId = createQuestion(eventId, false);
        publish(eventId);

        mockMvc.perform(post("/api/organizer/events/{eventId}/registration-questions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest(true)))
                .andExpect(status().isConflict());
        mockMvc.perform(put("/api/organizer/events/{eventId}/registration-questions/{questionId}", eventId, questionId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest(true)))
                .andExpect(status().isConflict())
                .andExpect(MATCHES_CONTRACT);
        mockMvc.perform(get("/api/events/{eventId}/registration-questions", eventId))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].required").value(false));
    }

    @Test
    void publishWaitsForAnInFlightQuestionAndCarriesIt() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Racing Question " + UUID.randomUUID(), 20)).get("id").asText());
        CompletableFuture<Void> publishing = new CompletableFuture<>();

        UUID questionId = transactionTemplate.execute(status -> {
            UUID id = setupService.createQuestion(ORGANIZER_ID, eventId,
                    new RegistrationQuestionRequestDTO("Dietary restrictions?", QuestionType.TEXT, true, 1, true)).id();
            CompletableFuture.runAsync(() -> {
                try {
                    publish(eventId);
                    publishing.complete(null);
                } catch (Throwable failure) {
                    publishing.completeExceptionally(failure);
                }
            });
            awaitLockWaiters(1);
            assertThat(publishing).isNotDone();
            return id;
        });

        publishing.get(10, TimeUnit.SECONDS);
        EventOutboxMessage eventPublished = outboxMessage(eventId, "EventPublished").orElseThrow();
        assertThat(objectMapper.readTree(eventPublished.getPayloadJson()).get("registrationQuestions"))
                .isEqualTo(objectMapper.readTree("[{\"questionId\":\"" + questionId + "\",\"required\":true}]"));
    }

    @Test
    void eventThatAlreadyStartedCannotBePublished() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Started " + UUID.randomUUID(), 20)).get("id").asText());
        moveEventTimes(eventId, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));

        mockMvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Events that have already started cannot be published"));

        assertThat(eventRepository.findById(eventId).orElseThrow().getStatus()).isEqualTo(EventStatus.DRAFT);
        assertThat(outboxMessage(eventId, "EventPublished")).isEmpty();
    }

    @Test
    void publicListHidesEndedEventsButKeepsOnesInProgress() throws Exception {
        String endedTitle = "Ended " + UUID.randomUUID();
        String inProgressTitle = "In Progress " + UUID.randomUUID();
        UUID ended = UUID.fromString(objectMapper.readTree(createDraftEvent(endedTitle, 20)).get("id").asText());
        UUID inProgress = UUID.fromString(objectMapper.readTree(createDraftEvent(inProgressTitle, 20)).get("id").asText());
        publish(ended);
        publish(inProgress);

        moveEventTimes(ended, Instant.now().minusSeconds(7200), Instant.now().minusSeconds(60));
        moveEventTimes(inProgress, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));

        mockMvc.perform(get("/api/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", not(hasItem(endedTitle))))
                .andExpect(jsonPath("$[*].title", hasItem(inProgressTitle)));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "POST,   /speakers,      speakers",
            "PUT,    /speakers/{id}, speakers",
            "DELETE, /speakers/{id}, speakers",
            "POST,   /sessions,      sessions",
            "PUT,    /sessions/{id}, sessions",
            "DELETE, /sessions/{id}, sessions",
            "POST,   /surveys,       surveys"
    })
    void cancelledEventRejectsAgendaAndSurveyWrites(HttpMethod method, String subPath, String resource) throws Exception {
        String created = createDraftEvent("Cancelled Setup " + UUID.randomUUID(), 20);
        UUID eventId = UUID.fromString(objectMapper.readTree(created).get("id").asText());
        mockMvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk());

        mockMvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId, UUID.randomUUID())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody(resource, Instant.parse(objectMapper.readTree(created).get("startsAt").asText()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Cancelled events cannot be changed"));

        mockMvc.perform(get("/api/organizer/events/{eventId}/" + resource, eventId)
                        .headers(organizerHeaders()))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void sessionWriteWaitsForAnInFlightCancelAndIsThenRejected() throws Exception {
        String created = createDraftEvent("Racing Cancel " + UUID.randomUUID(), 20);
        UUID eventId = UUID.fromString(objectMapper.readTree(created).get("id").asText());
        Instant eventStart = Instant.parse(objectMapper.readTree(created).get("startsAt").asText());
        CompletableFuture<Integer> sessionWrite = new CompletableFuture<>();

        transactionTemplate.executeWithoutResult(status -> {
            eventService.cancel(ORGANIZER_ID, eventId);
            CompletableFuture.runAsync(() -> {
                try {
                    sessionWrite.complete(mockMvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                                    .headers(organizerHeaders())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(sessionRequest("Too Late", eventStart)))
                            .andReturn().getResponse().getStatus());
                } catch (Throwable failure) {
                    sessionWrite.completeExceptionally(failure);
                }
            });
            awaitLockWaiters(1);
            assertThat(sessionWrite).isNotDone();
        });

        assertThat(sessionWrite.get(10, TimeUnit.SECONDS)).isEqualTo(409);
    }

    @Test
    void draftUpdateDuringPublishWaitsThenIsRejectedAsNotADraft() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Update While Publishing " + UUID.randomUUID(), 20)).get("id").asText());
        CompletableFuture<MockHttpServletResponse> updating = new CompletableFuture<>();

        transactionTemplate.executeWithoutResult(status -> {
            eventService.publish(ORGANIZER_ID, eventId);
            CompletableFuture.runAsync(() -> {
                try {
                    updating.complete(mockMvc.perform(put("/api/organizer/events/{eventId}", eventId)
                                    .headers(organizerHeaders())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(eventRequest("Too Late", 25)))
                            .andReturn().getResponse());
                } catch (Throwable failure) {
                    updating.completeExceptionally(failure);
                }
            });
            awaitLockWaiters(1);
            assertThat(updating).isNotDone();
        });

        MockHttpServletResponse response = updating.get(10, TimeUnit.SECONDS);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("Only draft events can be updated");
    }

    @Test
    void cancelDuringPublishWaitsThenCancelsThePublishedEvent() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Cancel While Publishing " + UUID.randomUUID(), 20)).get("id").asText());
        CompletableFuture<Integer> cancelling = new CompletableFuture<>();

        transactionTemplate.executeWithoutResult(status -> {
            eventService.publish(ORGANIZER_ID, eventId);
            CompletableFuture.runAsync(() -> {
                try {
                    cancelling.complete(mockMvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                            .headers(organizerHeaders())).andReturn().getResponse().getStatus());
                } catch (Throwable failure) {
                    cancelling.completeExceptionally(failure);
                }
            });
            awaitLockWaiters(1);
            assertThat(cancelling).isNotDone();
        });

        assertThat(cancelling.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        assertThat(rowStatus(eventId, "EventCancelled")).isEqualTo(OutboxStatus.PENDING);
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("invalidSetupFields")
    void rejectsOversizedListsMissingRequiredFlagsAndNonHttpsUrls(String resource, String field, Object value, String errorField) throws Exception {
        String created = createDraftEvent("Invalid " + resource + " " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(created).get("id").asText();
        Map<String, Object> body = new HashMap<>(objectMapper.readValue(
                setupBody(resource, Instant.parse(objectMapper.readTree(created).get("startsAt").asText())), Map.class));
        body.put(field, value);

        mockMvc.perform((resource.isEmpty()
                        ? put("/api/organizer/events/{eventId}", eventId)
                        : post("/api/organizer/events/{eventId}/" + resource, eventId))
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['" + errorField + "']").exists());
    }

    @ParameterizedTest(name = "{0} {2}")
    @MethodSource("singleLineSetupFields")
    void setupTextRejectsControlCharacters_EVT1(String resource, String field, String errorField, Object value) throws Exception {
        String created = createDraftEvent("Single line " + resource + " " + UUID.randomUUID(), 20);
        String eventId = objectMapper.readTree(created).get("id").asText();
        Map<String, Object> body = new HashMap<>(objectMapper.readValue(
                setupBody(resource, Instant.parse(objectMapper.readTree(created).get("startsAt").asText())), Map.class));
        body.put(field, value);

        mockMvc.perform((resource.isEmpty()
                        ? put("/api/organizer/events/{eventId}", eventId)
                        : post("/api/organizer/events/{eventId}/" + resource, eventId))
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['" + errorField + "']").exists());
    }

    static Stream<Arguments> singleLineSetupFields() {
        String twoLines = "Line\nbreak";
        Map<String, Object> twoLineQuestion = new HashMap<>(SURVEY_QUESTION);
        twoLineQuestion.put("questionText", twoLines);
        return Stream.of(
                Arguments.of("", "category", "category", twoLines),
                Arguments.of("", "venueName", "venueName", twoLines),
                Arguments.of("", "venueCity", "venueCity", twoLines),
                Arguments.of("", "venueAddress", "venueAddress", twoLines),
                Arguments.of("registration-types", "name", "name", twoLines),
                Arguments.of("registration-questions", "questionText", "questionText", twoLines),
                Arguments.of("speakers", "name", "name", twoLines),
                Arguments.of("speakers", "title", "title", twoLines),
                Arguments.of("speakers", "organization", "organization", twoLines),
                Arguments.of("sessions", "title", "title", twoLines),
                Arguments.of("sessions", "roomName", "roomName", twoLines),
                Arguments.of("surveys", "title", "title", twoLines),
                Arguments.of("surveys", "questions", "questions[0].questionText", List.of(twoLineQuestion))
        );
    }

    static Stream<Arguments> invalidSetupFields() {
        Map<String, Object> questionWithoutRequired = new HashMap<>(SURVEY_QUESTION);
        questionWithoutRequired.remove("required");
        return Stream.of(
                Arguments.of("registration-questions", "required", null, "required"),
                Arguments.of("surveys", "questions", Collections.nCopies(51, SURVEY_QUESTION), "questions"),
                Arguments.of("surveys", "questions", List.of(questionWithoutRequired), "questions[0].required"),
                Arguments.of("surveys", "questions", null, "questions"),
                Arguments.of("surveys", "questions", List.of(), "questions"),
                Arguments.of("surveys", "questions", Collections.singletonList(null), "questions[0]"),
                Arguments.of("sessions", "speakerIds", Stream.generate(UUID::randomUUID).limit(51).toList(), "speakerIds"),
                Arguments.of("sessions", "speakerIds", Collections.singletonList(null), "speakerIds[0]"),
                Arguments.of("speakers", "photoUrl", "javascript:alert(1)", "photoUrl"),
                Arguments.of("", "bannerImageUrl", "http://example.com/banner.png", "bannerImageUrl")
        );
    }

    @Test
    void requestIdFromTheGatewayReachesTheOutboxRowAndTheMessageHeader() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Traced " + UUID.randomUUID(), 30)).get("id").asText());

        mockMvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders())
                        .header("X-Request-ID", "req-123"))
                .andExpect(status().isOk());

        EventOutboxMessage row = outboxMessage(eventId, "EventPublished").orElseThrow();
        assertThat(row.getRequestId()).isEqualTo("req-123");
        brokerReplies(BrokerReply.ACK);
        outboxPublisher.publishPending();
        ArgumentCaptor<MessagePostProcessor> sent = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate).convertAndSend(eq("qeue.events"), eq("event.published.v1"), eq(row.getPayloadJson()),
                sent.capture(), any(CorrelationData.class));
        Message message = sent.getValue().postProcessMessage(new Message(new byte[0], new MessageProperties()));
        assertThat(message.getMessageProperties().getHeaders()).containsEntry("X-Request-ID", "req-123");
    }

    @Test
    void publisherSendsRowsInInsertOrderEvenWhenCreatedAtDisagrees() {
        brokerReplies(BrokerReply.ACK);
        while (outboxPublisher.publishPending() > 0) {
            // drain rows left by other tests so only these two are sent below
        }
        clearInvocations(rabbitTemplate);
        brokerReplies(BrokerReply.ACK);
        outboxRepository.saveAndFlush(outboxRow("first"));
        EventOutboxMessage second = outboxRepository.saveAndFlush(outboxRow("second"));
        jdbcTemplate.update("UPDATE event_outbox_messages SET created_at = created_at - interval '1 minute' WHERE id = ?", second.getId());

        outboxPublisher.publishPending();

        ArgumentCaptor<Object> payloads = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, times(2)).convertAndSend(anyString(), anyString(), payloads.capture(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        assertThat(payloads.getAllValues()).containsExactly("first", "second");
    }

    @Test
    void publisherDrainsABacklogLargerThanOneBatchInOneRun() {
        brokerReplies(BrokerReply.ACK);
        while (outboxPublisher.publishPending() > 0) {
            // drain rows left by other tests so the count below is exact
        }
        List<EventOutboxMessage> backlog = IntStream.range(0, 101).mapToObj(i -> outboxRow("{}")).toList();
        outboxRepository.saveAll(backlog);

        assertThat(outboxPublisher.publishPending()).isEqualTo(101);

        assertThat(outboxRepository.findAllById(backlog.stream().map(EventOutboxMessage::getId).toList()))
                .extracting(EventOutboxMessage::getStatus).containsOnly(OutboxStatus.PUBLISHED);
    }

    @Test
    void lockWaitPastTimeoutGivesServiceUnavailable() throws Exception {
        UUID eventId = UUID.fromString(objectMapper.readTree(createDraftEvent("Busy " + UUID.randomUUID(), 20)).get("id").asText());

        int status = transactionTemplate.execute(tx -> {
            eventService.cancel(ORGANIZER_ID, eventId);
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return mockMvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                            .headers(organizerHeaders())).andReturn().getResponse().getStatus();
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
            }).orTimeout(15, TimeUnit.SECONDS).join();
        });

        assertThat(status).isEqualTo(503);
    }

    @Test
    void readinessChecksDatabaseAndBrokerButLivenessChecksNeither() {
        assertThat(healthGroups.get("readiness").isMember("db")).isTrue();
        assertThat(healthGroups.get("readiness").isMember("rabbit")).isTrue();
        assertThat(healthGroups.get("liveness").isMember("db")).isFalse();
    }

    @Test
    void actuatorReportsReadinessAndLiveness() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    private org.springframework.http.HttpHeaders organizerHeaders() {
        return organizerHeaders(ORGANIZER_ID);
    }

    private org.springframework.http.HttpHeaders organizerHeaders(UUID organizerId) {
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.add("X-User-Id", organizerId.toString());
        headers.add("X-User-Email", organizerId + "@example.com");
        headers.add("X-User-Name", "Organizer");
        headers.add("X-User-Role", "ORGANIZER");
        return headers;
    }

    private String eventRequest(String title, int capacity) throws Exception {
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

    private String createDraftEvent(String title, int capacity) throws Exception {
        return mockMvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(title, capacity)))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    // The API only accepts future times, so tests move an event into the past directly.
    private void moveEventTimes(UUID eventId, Instant startsAt, Instant endsAt) {
        Event event = eventRepository.findById(eventId).orElseThrow();
        event.setStartsAt(startsAt);
        event.setEndsAt(endsAt);
        eventRepository.save(event);
    }

    private static EventOutboxMessage outboxRow(String payload) {
        EventOutboxMessage row = new EventOutboxMessage();
        row.setAggregateId(UUID.randomUUID());
        row.setEventType("EventPublished");
        row.setRoutingKey("event.published.v1");
        row.setPayloadJson(payload);
        row.setStatus(OutboxStatus.PENDING);
        return row;
    }

    private Optional<EventOutboxMessage> outboxMessage(UUID aggregateId, String eventType) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getAggregateId().equals(aggregateId) && row.getEventType().equals(eventType))
                .findFirst();
    }

    /** Blocks until that many connections wait on a row lock, so "still waiting" is observed, not guessed from a timeout. */
    private void awaitLockWaiters(int expected) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            jdbcTemplate.queryForList("select pg_stat_clear_snapshot()");
            Integer waiting = jdbcTemplate.queryForObject(
                    "select count(*) from pg_stat_activity where wait_event_type = 'Lock' and datname = current_database()",
                    Integer.class
            );
            if (waiting != null && waiting >= expected) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            }
        }
        throw new AssertionError("Expected " + expected + " transactions waiting on the row lock");
    }

    private OutboxStatus rowStatus(UUID aggregateId, String eventType) {
        return outboxMessage(aggregateId, eventType).orElseThrow().getStatus();
    }

    /** A valid request body for the event ("") or one of its setup resources; publish and cancel take none. */
    private String setupBody(String resource, Instant eventStart) throws Exception {
        return switch (resource) {
            case "" -> eventRequest("Changed", 25);
            case "registration-questions" -> questionRequest(true);
            case "registration-types" -> objectMapper.writeValueAsString(Map.of(
                    "name", "Student", "description", "Student attendee", "capacity", 10, "active", true, "sortOrder", 1));
            case "speakers" -> objectMapper.writeValueAsString(Map.of(
                    "name", "Changed", "title", "Speaker", "organization", "Testing", "bio", "Test speaker"));
            case "sessions" -> sessionRequest("Changed", eventStart);
            case "surveys" -> objectMapper.writeValueAsString(Map.of("title", "Feedback", "questions", List.of(SURVEY_QUESTION)));
            default -> "";
        };
    }

    private void publish(UUID eventId) throws Exception {
        mockMvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders()))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT);
    }

    private String questionRequest(boolean required) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "questionText", "Dietary restrictions?",
                "questionType", "TEXT",
                "required", required,
                "sortOrder", 1,
                "active", true
        ));
    }

    private String createQuestion(UUID eventId, boolean required) throws Exception {
        String response = mockMvc.perform(post("/api/organizer/events/{eventId}/registration-questions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest(required)))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    private JsonNode createSurvey(UUID eventId) throws Exception {
        String response = mockMvc.perform(post("/api/organizer/events/{eventId}/surveys", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Feedback",
                                "questions", List.of(SURVEY_QUESTION)
                        ))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.status").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response);
    }

    private String createSpeaker(String eventId, String name) throws Exception {
        String response = mockMvc.perform(post("/api/organizer/events/{eventId}/speakers", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", name,
                                "title", "Speaker",
                                "organization", "Testing",
                                "bio", "Test speaker"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    private String createSession(String eventId, Instant eventStart, String speakerId) throws Exception {
        String response = mockMvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Opening Session", eventStart, speakerId)))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    private String sessionRequest(String title, Instant eventStart, String... speakerIds) throws Exception {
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

    enum BrokerReply { ACK, NACK, RETURNED, THROWS }

    /** The next send gets {@code first}; every later send is acked. */
    private void brokerReplies(BrokerReply first) {
        doAnswer(reply(first)).doAnswer(reply(BrokerReply.ACK))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    private static Answer<Void> reply(BrokerReply reply) {
        return invocation -> {
            if (reply == BrokerReply.THROWS) {
                throw new AmqpConnectException(new ConnectException("broker down"));
            }
            CorrelationData correlation = invocation.getArgument(4);
            if (reply == BrokerReply.RETURNED) {
                correlation.setReturned(new ReturnedMessage(
                        new Message(new byte[0], new MessageProperties()), 312, "NO_ROUTE", invocation.getArgument(0), invocation.getArgument(1)));
            }
            correlation.getFuture().complete(new CorrelationData.Confirm(reply != BrokerReply.NACK, reply == BrokerReply.NACK ? "nack" : null));
            return null;
        };
    }
}
