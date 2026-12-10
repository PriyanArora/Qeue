package io.github.priyanarora.qeue.registrationservice;

import io.github.priyanarora.qeue.registrationservice.analytics.AnalyticsRepository;
import io.github.priyanarora.qeue.registrationservice.analytics.TypeCount;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventoryConsumer;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventoryMessage;
import io.github.priyanarora.qeue.registrationservice.inventory.EventInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.inventory.QuestionType;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationQuestionInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationQuestionInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.RegistrationTypeInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.inventory.SurveyQuestionInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.SurveyQuestionInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.outbox.OutboxStatus;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxMessage;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxPublisher;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutboxRepository;
import io.github.priyanarora.qeue.registrationservice.registration.CheckInStatus;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRepository;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRequestDTO;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationService;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus;
import io.github.priyanarora.qeue.registrationservice.registration.TicketCodes;
import io.github.priyanarora.qeue.registrationservice.ticket.CheckInRequestDTO;
import io.github.priyanarora.qeue.registrationservice.ticket.TicketService;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

import java.net.ConnectException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "qeue.ticket.secret=test-ticket-secret-with-at-least-32-bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RegistrationControllerIntegrationTests {
    private static final UUID ATTENDEE_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1");
    private static final String ATTENDEE_EMAIL = "attendee@qeue.local";
    private static final String ATTENDEE_NAME = "Zoë 李";
    // Security: the gateway checks the bearer token and services trust the X-User-* headers it forwards.
    // format.email: the CSV test registers a formula-like email on purpose.
    private static final ResultMatcher MATCHES_CONTRACT = openApi().isValid(OpenApiInteractionValidator
            .createForSpecificationUrl("../../contracts/openapi/registration-api.yaml")
            .withLevelResolver(LevelResolver.create()
                    .withLevel("validation.request.security", ValidationReport.Level.IGNORE)
                    .withLevel("validation.response.body.schema.format.email", ValidationReport.Level.IGNORE)
                    .build())
            .build());

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EventInventoryRepository inventoryRepository;

    @Autowired
    private RegistrationRepository registrationRepository;

    @Autowired
    private AnalyticsRepository analyticsRepository;

    @Autowired
    private RegistrationOutboxRepository outboxRepository;

    @Autowired
    private RegistrationTypeInventoryRepository typeInventoryRepository;

    @Autowired
    private RegistrationQuestionInventoryRepository questionInventoryRepository;

    @Autowired
    private SurveyQuestionInventoryRepository surveyQuestionInventoryRepository;

    @Autowired
    private RegistrationService registrationService;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private EventInventoryConsumer eventInventoryConsumer;

    @Autowired
    private RegistrationOutboxPublisher outboxPublisher;

    @Autowired
    private TicketCodes ticketCodes;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private HealthEndpointGroups healthGroups;

    @Test
    void listsCurrentAttendeeRegistrations() throws Exception {
        mockMvc.perform(get("/api/me/registrations")
                        .headers(attendeeHeaders(UUID.randomUUID(), "list@example.com")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void rejectsRegistrationRouteWithoutAttendeeRole() throws Exception {
        UUID eventId = UUID.randomUUID();
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.add("X-User-Id", UUID.randomUUID().toString());
        headers.add("X-User-Email", "organizer@example.com");
        headers.add("X-User-Name", "Organizer");
        headers.add("X-User-Role", "ORGANIZER");

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(headers)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("wrong-role-" + eventId)))
                .andExpect(status().isForbidden())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.detail").value("Attendee role is required"));
    }

    @Test
    void rejectsRequestWithoutUserHeadersAsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/me/registrations"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.instance").value("/api/me/registrations"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "organizer"})
    void unknownRoleHeaderIsUnauthorized_AUTH10(String role) throws Exception {
        mockMvc.perform(get("/api/me/registrations")
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Email", "caller@example.com")
                        .header("X-User-Name", "Caller")
                        .header("X-User-Role", role))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Sign-in is required"));
    }

    @Test
    void frameworkErrorsAreClientErrorsNotServerErrors() throws Exception {
        UUID organizerId = UUID.randomUUID();
        EventInventory inventory = inventory(UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED);
        inventory.setOrganizerId(organizerId);
        inventoryRepository.saveAndFlush(inventory);

        mockMvc.perform(get("/api/me/registrations/not-a-uuid/ticket")
                        .headers(attendeeHeaders(UUID.randomUUID(), "bad-id@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/me/registrations")
                        .headers(attendeeHeaders(UUID.randomUUID(), "bad-verb@example.com")))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(get("/api/organizer/events/{eventId}/registrations", inventory.getEventId())
                        .headers(organizerHeaders(organizerId))
                        .queryParam("status", "PENDING"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/organizer/events/{eventId}/registrations", inventory.getEventId())
                        .headers(organizerHeaders(organizerId))
                        .queryParam("sort", "nameAsc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void exposesActuatorProbes() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void enforcesUniqueActiveRegistrationRule() {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 10, 0, EventStatus.PUBLISHED));
        registrationRepository.saveAndFlush(registration(eventId, attendeeId, "one"));

        assertThatThrownBy(() -> registrationRepository.saveAndFlush(registration(eventId, attendeeId, "two")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void registersWhenCapacityAvailableAndWritesOutbox() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 2, 0, EventStatus.PUBLISHED));

        String response = mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(ATTENDEE_ID, ATTENDEE_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("available-" + eventId)))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.eventId").value(eventId.toString()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID registrationId = UUID.fromString(objectMapper.readTree(response).get("registrationId").asText());

        assertThat(registrationRepository.findById(registrationId).orElseThrow().getAttendeeDisplayNameSnapshot())
                .isEqualTo(ATTENDEE_NAME);
        EventInventory updated = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(updated.getConfirmedCount()).isEqualTo(1);

        assertThat(outboxMessage(registrationId, "RegistrationConfirmed")
                .orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);
    }

    @Test
    void rejectsSoldOutEvent() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 1, 1, EventStatus.PUBLISHED));

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "soldout@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("soldout-" + eventId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Event is sold out"));
    }

    @Test
    void rejectsCancelledEvent() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 10, 0, EventStatus.CANCELLED));

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "cancelled@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("cancelled-" + eventId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Event is not available for registration"));
    }

    @Test
    void rejectsDuplicateRegistrationForDifferentIdempotencyKey() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 10, 0, EventStatus.PUBLISHED));

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "duplicate@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("duplicate-one")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "duplicate@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("duplicate-two")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Attendee is already registered for this event"));
    }

    @Test
    void returnsSameRegistrationForRepeatedIdempotencyKey() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 10, 0, EventStatus.PUBLISHED));

        String firstResponse = mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "idempotent@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("same-key")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String secondResponse = mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "idempotent@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("same-key")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(objectMapper.readTree(secondResponse).get("registrationId").asText())
                .isEqualTo(objectMapper.readTree(firstResponse).get("registrationId").asText());
    }

    @Test
    void concurrentRegistrationsDoNotExceedCapacity() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 1, 0, EventStatus.PUBLISHED));

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> tryRegister(eventId, UUID.randomUUID(), "concurrent-one@example.com", "concurrent-one"));
            var second = executor.submit(() -> tryRegister(eventId, UUID.randomUUID(), "concurrent-two@example.com", "concurrent-two"));

            executor.shutdown();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
            int successes = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);

            assertThat(successes).isEqualTo(1);
            assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
        }
    }

    @Test
    void cancelsOwnedRegistrationAndWritesOutbox() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 3, 0, EventStatus.PUBLISHED));

        String registerResponse = mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "cancel-own@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("cancel-own")))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        String registrationId = objectMapper.readTree(registerResponse).get("registrationId").asText();

        mockMvc.perform(delete("/api/registrations/{registrationId}", registrationId)
                        .headers(attendeeHeaders(attendeeId, "cancel-own@example.com")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(0);
        RegistrationOutboxMessage cancelled = outboxMessage(UUID.fromString(registrationId), "RegistrationCancelled").orElseThrow();
        assertThat(cancelled.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(objectMapper.readTree(cancelled.getPayloadJson()).get("reason").asText()).isEqualTo("ATTENDEE");
    }

    @Test
    void allowsNewRegistrationAfterCancellationAndCanCancelAgain() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 3, 0, EventStatus.PUBLISHED));

        String firstRegistrationId = registerAndReadId(eventId, attendeeId, "repeat-cancel@example.com", "repeat-first");

        mockMvc.perform(delete("/api/registrations/{registrationId}", firstRegistrationId)
                        .headers(attendeeHeaders(attendeeId, "repeat-cancel@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        String secondRegistrationId = registerAndReadId(eventId, attendeeId, "repeat-cancel@example.com", "repeat-second");

        mockMvc.perform(delete("/api/registrations/{registrationId}", secondRegistrationId)
                        .headers(attendeeHeaders(attendeeId, "repeat-cancel@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(0);
    }

    @Test
    void rejectsCancellingAnotherAttendeesRegistration() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 3, 0, EventStatus.PUBLISHED));

        String registerResponse = mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(ownerId, "owner@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("owner-key")))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String registrationId = objectMapper.readTree(registerResponse).get("registrationId").asText();

        mockMvc.perform(delete("/api/registrations/{registrationId}", registrationId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "other@example.com")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Cannot cancel another attendee's registration"));
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', value = {
            "false, 403, Cannot view another attendee's ticket",
            "true,  409, Only confirmed registrations have tickets"
    })
    void ticketIsOnlyForItsOwnAttendeeWhileConfirmed(boolean cancelledByOwner, int expectedStatus, String expectedDetail) throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 3, 0, EventStatus.PUBLISHED));
        String registrationId = registerAndReadId(eventId, ownerId, "ticket-owner@example.com", "ticket-owner");
        if (cancelledByOwner) {
            mockMvc.perform(delete("/api/registrations/{registrationId}", registrationId)
                            .headers(attendeeHeaders(ownerId, "ticket-owner@example.com")))
                    .andExpect(status().isOk());
        }
        UUID readerId = cancelledByOwner ? ownerId : UUID.randomUUID();

        mockMvc.perform(get("/api/me/registrations/{registrationId}/ticket", registrationId)
                        .headers(attendeeHeaders(readerId, "ticket-reader@example.com")))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.detail").value(expectedDetail));
    }

    @ParameterizedTest
    @CsvSource({
            "OTHER_EVENT, 409, Registration type is not available",
            "INACTIVE,    409, Registration type is not available",
            "MISSING,     400, Registration type is required"
    })
    void registrationNeedsAnActiveTypeOfThisEvent(String typeCase, int expectedStatus, String expectedDetail) throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, UUID.randomUUID(), "Standard", 5));
        RegistrationTypeInventory inactive = typeInventory(eventId, UUID.randomUUID(), "Retired", 5);
        inactive.setActive(false);
        typeInventoryRepository.saveAndFlush(inactive);
        UUID otherEventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(otherEventId, 5, 0, EventStatus.PUBLISHED));
        RegistrationTypeInventory otherEvents = typeInventoryRepository.saveAndFlush(typeInventory(otherEventId, UUID.randomUUID(), "Elsewhere", 5));
        Map<String, Object> body = new HashMap<>(Map.of("idempotencyKey", "type-" + eventId));
        body.put("registrationTypeId", switch (typeCase) {
            case "OTHER_EVENT" -> otherEvents.getRegistrationTypeId();
            case "INACTIVE" -> inactive.getRegistrationTypeId();
            default -> null;
        });

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "typed@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.detail").value(expectedDetail));

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
    }

    @Test
    void eventPublishedMessageUpsertsInventory() throws Exception {
        UUID eventId = UUID.randomUUID();

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Projected Java Day", 44), null);

        EventInventory inventory = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(inventory.getTitle()).isEqualTo("Projected Java Day");
        assertThat(inventory.getCapacity()).isEqualTo(44);
        assertThat(inventory.getConfirmedCount()).isEqualTo(0);
        assertThat(inventory.getEventStatus()).isEqualTo(EventStatus.PUBLISHED);
    }

    @Test
    void eventPublishedMessageProjectsEachRegistrationType() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID vipId = UUID.randomUUID();

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Typed Lab", 30, Map.of("registrationTypes", List.of(
                Map.of("registrationTypeId", studentId, "name", "Student", "capacity", 20),
                Map.of("registrationTypeId", vipId, "name", "VIP", "capacity", 5)))), null);

        assertThat(typeInventoryRepository.findAllById(List.of(studentId, vipId)))
                .extracting(RegistrationTypeInventory::getRegistrationTypeId, RegistrationTypeInventory::getEventId,
                        RegistrationTypeInventory::getName, RegistrationTypeInventory::getCapacity,
                        RegistrationTypeInventory::getConfirmedCount, RegistrationTypeInventory::isActive)
                .containsExactlyInAnyOrder(
                        tuple(studentId, eventId, "Student", 20, 0, true),
                        tuple(vipId, eventId, "VIP", 5, 0, true));
    }

    @Test
    void replayedMessagesKeepEachProjectedQuestionOnce() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID registrationQuestionId = UUID.randomUUID();
        UUID surveyQuestionId = UUID.randomUUID();
        String published = eventMessage("EventPublished", eventId, "Replay Lab", 10, Map.of("registrationQuestions", List.of(
                Map.of("questionId", registrationQuestionId, "required", true))));
        String survey = surveyMessage(eventId, surveyId, List.of(surveyQuestion(surveyQuestionId, true, "RATING_1_TO_5")));

        for (int delivery = 0; delivery < 2; delivery++) {
            eventInventoryConsumer.consumeEventMessage(published, null);
            eventInventoryConsumer.consumeEventMessage(survey, null);
        }

        assertThat(questionInventoryRepository.findByEventId(eventId))
                .extracting(RegistrationQuestionInventory::getQuestionId, RegistrationQuestionInventory::isRequired)
                .containsExactly(tuple(registrationQuestionId, true));
        assertThat(surveyQuestionInventoryRepository.findBySurveyId(surveyId))
                .extracting(SurveyQuestionInventory::getQuestionId, SurveyQuestionInventory::isRequired, SurveyQuestionInventory::getQuestionType)
                .containsExactly(tuple(surveyQuestionId, true, QuestionType.RATING_1_TO_5));
    }

    // The same field list event-service pins in eventMessagesCarryExactlyTheFieldsRegistrationServiceParses.
    @Test
    void messageRecordAcceptsExactlyTheFieldsEventServiceSends() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        String json = objectMapper.writeValueAsString(Map.of(
                "eventType", "EventPublished", "eventId", eventId, "organizerId", UUID.randomUUID(), "title", "Shape",
                "startsAt", Instant.now().plusSeconds(60), "capacity", 5, "venueName", "Hall", "timezone", "UTC",
                "registrationTypes", List.of(Map.of("registrationTypeId", typeId, "name", "General", "capacity", 5)),
                "registrationQuestions", List.of(Map.of("questionId", questionId, "required", true))));

        EventInventoryMessage message = objectMapper.readerFor(EventInventoryMessage.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .readValue(json);

        assertThat(message.registrationTypes()).extracting(EventInventoryMessage.RegistrationTypeProjection::registrationTypeId).containsExactly(typeId);
        assertThat(message.registrationQuestions()).extracting(EventInventoryMessage.QuestionProjection::questionId).containsExactly(questionId);
        assertThat(message).hasNoNullFieldsOrPropertiesExcept("surveyId", "questions");
    }

    @Test
    void duplicateEventPublishedMessageDoesNotResetConfirmedCount() throws Exception {
        UUID eventId = UUID.randomUUID();

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Projected Capacity Lab", 10), null);
        EventInventory inventory = inventoryRepository.findById(eventId).orElseThrow();
        inventory.setConfirmedCount(2);
        inventoryRepository.saveAndFlush(inventory);

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Projected Capacity Lab", 10), null);

        EventInventory projectedAgain = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(projectedAgain.getConfirmedCount()).isEqualTo(2);
        assertThat(projectedAgain.getEventStatus()).isEqualTo(EventStatus.PUBLISHED);
    }

    @Test
    void eventCancelledMessageMarksInventoryCancelled() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 10, 3, EventStatus.PUBLISHED));

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventCancelled", eventId, "Cancelled Projection Lab", 10), null);

        EventInventory inventory = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(inventory.getConfirmedCount()).isEqualTo(0);
        assertThat(inventory.getEventStatus()).isEqualTo(EventStatus.CANCELLED);
    }

    @Test
    void publisherSendsRegistrationConfirmedMessageAndMarksItPublished() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 3, 0, EventStatus.PUBLISHED));

        String registrationId = registerAndReadId(eventId, attendeeId, "rabbit-confirmed@example.com", "rabbit-confirmed");
        brokerConfirms(true);

        outboxPublisher.publishPending();

        assertThat(confirmedRowStatus(UUID.fromString(registrationId))).isEqualTo(OutboxStatus.PUBLISHED);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(
                eq("qeue.events"),
                eq("registration.confirmed.v1"),
                anyString(),
                any(MessagePostProcessor.class),
                any(CorrelationData.class)
        );
    }

    @Test
    void organizerCanFilterSortAndExportRegistrationAnswers() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, 5, 0, EventStatus.PUBLISHED);
        inventory.setOrganizerId(organizerId);
        inventoryRepository.saveAndFlush(inventory);
        transactionTemplate.executeWithoutResult(status -> questionInventoryRepository.insertIfAbsent(questionId, eventId, false));

        register(eventId, UUID.randomUUID(), "zulu@example.com", "zulu-key", List.of());
        register(eventId, UUID.randomUUID(), "alpha@example.com", "alpha-key", List.of(Map.of(
                "questionId", questionId,
                "answerText", "Vegetarian"
        )));
        Registration cancelled = registration(eventId, UUID.randomUUID(), "cancelled-key");
        cancelled.setAttendeeEmail("beta@example.com");
        cancelled.setStatus(RegistrationStatus.CANCELLED);
        registrationRepository.saveAndFlush(cancelled);
        UUID typeId = UUID.randomUUID();
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "VIP", 5));
        Registration vip = registration(eventId, UUID.randomUUID(), "vip-key");
        vip.setAttendeeEmail("mike@example.com");
        vip.setRegistrationTypeId(typeId);
        registrationRepository.saveAndFlush(vip);

        mockMvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("query", "example.com")
                        .queryParam("status", "CONFIRMED")
                        .queryParam("sort", "emailAsc"))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[*].attendeeEmail").value(org.hamcrest.Matchers.contains(
                        "alpha@example.com", "mike@example.com", "zulu@example.com")))
                .andExpect(jsonPath("$[0].answers[0].answerText").value("Vegetarian"));

        mockMvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                        .headers(organizerHeaders(organizerId))
                        .queryParam("registrationTypeId", typeId.toString()))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[*].attendeeEmail").value(org.hamcrest.Matchers.contains("mike@example.com")));

        mockMvc.perform(get("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(content -> assertThat(content.getResponse().getContentAsString()).contains(questionId + "=Vegetarian"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "GET,  /registrations",
            "GET,  /registrations/export.csv",
            "GET,  /registrations/{id}",
            "POST, /check-in",
            "GET,  /analytics",
            "GET,  /surveys/{id}/responses"
    })
    void anotherOrganizerCannotReachTheEvent(HttpMethod method, String subPath) throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));

        mockMvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId, UUID.randomUUID())
                        .headers(organizerHeaders(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ticketCode\":\"ANY-CODE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Organizer does not own this event"));
    }

    @Test
    void checkInUsesTicketCodeOnceAndRejectsCancelledRegistrations() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, 5, 0, EventStatus.PUBLISHED);
        inventory.setOrganizerId(organizerId);
        inventoryRepository.saveAndFlush(inventory);

        String registrationId = registerAndReadId(eventId, attendeeId, "ticket@example.com", "ticket-key");
        String ticketResponse = mockMvc.perform(get("/api/me/registrations/{registrationId}/ticket", registrationId)
                        .headers(attendeeHeaders(attendeeId, "ticket@example.com")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        String ticketCode = objectMapper.readTree(ticketResponse).get("ticketCode").asText();

        mockMvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", ticketCode))))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.attendeeEmail").value("ticket@example.com"))
                .andExpect(jsonPath("$.checkedInAt").isNotEmpty())
                .andExpect(jsonPath("$.firstCheckIn").value(true));

        mockMvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", ticketCode))))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.attendeeEmail").value("ticket@example.com"))
                .andExpect(jsonPath("$.checkedInAt").isNotEmpty())
                .andExpect(jsonPath("$.firstCheckIn").value(false));

        UUID cancelledAttendeeId = UUID.randomUUID();
        String cancelledRegistrationId = registerAndReadId(eventId, cancelledAttendeeId, "cancelled-ticket@example.com", "cancelled-ticket-key");
        String cancelledTicketResponse = mockMvc.perform(get("/api/me/registrations/{registrationId}/ticket", cancelledRegistrationId)
                        .headers(attendeeHeaders(cancelledAttendeeId, "cancelled-ticket@example.com")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        String cancelledTicketCode = objectMapper.readTree(cancelledTicketResponse).get("ticketCode").asText();

        mockMvc.perform(delete("/api/registrations/{registrationId}", cancelledRegistrationId)
                        .headers(attendeeHeaders(cancelledAttendeeId, "cancelled-ticket@example.com")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", cancelledTicketCode))))
                .andExpect(status().isConflict())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.detail").value("Cancelled registrations cannot be checked in"));
    }

    @Test
    void registrationTypeCapacityIsEnforcedUnderConcurrentRegistrations() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 2, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "Student", 1));

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> tryRegister(eventId, UUID.randomUUID(), "type-one@example.com", "type-one", typeId));
            var second = executor.submit(() -> tryRegister(eventId, UUID.randomUUID(), "type-two@example.com", "type-two", typeId));

            executor.shutdown();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
            int successes = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);

            assertThat(successes).isEqualTo(1);
            assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
            assertThat(typeInventoryRepository.findById(typeId).orElseThrow().getConfirmedCount()).isEqualTo(1);
        }
    }

    @Test
    void analyticsCountsConfirmedCancelledCheckInsAndNoShows() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID firstAttendeeId = UUID.randomUUID();
        UUID secondAttendeeId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, 3, 0, EventStatus.PUBLISHED);
        inventory.setOrganizerId(organizerId);
        inventoryRepository.saveAndFlush(inventory);

        String firstRegistrationId = registerAndReadId(eventId, firstAttendeeId, "analytics-one@example.com", "analytics-one");
        String secondRegistrationId = registerAndReadId(eventId, secondAttendeeId, "analytics-two@example.com", "analytics-two");

        String ticketResponse = mockMvc.perform(get("/api/me/registrations/{registrationId}/ticket", firstRegistrationId)
                        .headers(attendeeHeaders(firstAttendeeId, "analytics-one@example.com")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        mockMvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", objectMapper.readTree(ticketResponse).get("ticketCode").asText()))))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT);

        mockMvc.perform(delete("/api/registrations/{registrationId}", secondRegistrationId)
                        .headers(attendeeHeaders(secondAttendeeId, "analytics-two@example.com")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT);

        mockMvc.perform(get("/api/organizer/events/{eventId}/analytics", eventId)
                        .headers(organizerHeaders(organizerId)))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.capacity").value(3))
                .andExpect(jsonPath("$.confirmedRegistrations").value(1))
                .andExpect(jsonPath("$.cancelledRegistrations").value(1))
                .andExpect(jsonPath("$.availableSeats").value(2))
                .andExpect(jsonPath("$.checkIns").value(1))
                .andExpect(jsonPath("$.noShows").value(0));
    }

    @Test
    void surveySubmissionRequiresConfirmedRegistrationAndRejectsDuplicateSubmission() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, 5, 0, EventStatus.PUBLISHED);
        inventory.setOrganizerId(organizerId);
        inventoryRepository.saveAndFlush(inventory);
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId, List.of(surveyQuestion(questionId, false, "TEXT"))), null);
        registerAndReadId(eventId, attendeeId, "survey@example.com", "survey-registration");

        String requestBody = objectMapper.writeValueAsString(Map.of("answers", List.of(Map.of(
                "questionId", questionId,
                "answerText", "Useful"
        ))));
        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$.answers[0].answerText").value("Useful"));

        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Survey already submitted"));

        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "not-registered@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Only confirmed attendees can submit this survey"));

        mockMvc.perform(get("/api/organizer/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(organizerHeaders(organizerId)))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[0].surveyId").value(surveyId.toString()));
    }

    @Test
    void concurrentCancelsOfOneRegistrationFreeOneSeat() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, UUID.randomUUID(), "stays@example.com", "double-cancel-other");
        UUID registrationId = UUID.fromString(registerAndReadId(eventId, attendeeId, "double-cancel@example.com", "double-cancel"));

        List<RegistrationStatus> results = runWhileLocked(
                () -> lockEvent(eventId),
                2,
                () -> registrationService.cancel(registrationId, attendeeId).status()
        );

        assertThat(results).containsExactly(RegistrationStatus.CANCELLED, RegistrationStatus.CANCELLED);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
        assertThat(outboxRows(registrationId, "RegistrationCancelled")).isEqualTo(1);
    }

    @Test
    void ticketReadIsStableReadOnlyAndNotCached() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        String registrationId = registerAndReadId(eventId, attendeeId, "stable-ticket@example.com", "stable-ticket");
        String hashBefore = registrationRepository.findById(UUID.fromString(registrationId)).orElseThrow().getTicketCodeHash();

        String first = readTicketCode(registrationId, attendeeId, "stable-ticket@example.com");
        String second = readTicketCode(registrationId, attendeeId, "stable-ticket@example.com");

        assertThat(first).matches("[A-Z2-7]{16}").isEqualTo(second);
        assertThat(registrationRepository.findById(UUID.fromString(registrationId)).orElseThrow().getTicketCodeHash())
                .isEqualTo(hashBefore)
                .isEqualTo(ticketCodes.hash(first));
    }

    @Test
    void concurrentScansOfOneTicketCheckInOnceAndWriteOneOutboxRow() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, 5, 0, EventStatus.PUBLISHED);
        inventory.setOrganizerId(organizerId);
        inventoryRepository.saveAndFlush(inventory);
        UUID registrationId = UUID.fromString(registerAndReadId(eventId, attendeeId, "double-scan@example.com", "double-scan"));
        String ticketCode = readTicketCode(registrationId.toString(), attendeeId, "double-scan@example.com");

        List<Boolean> firstCheckIns = runWhileLocked(
                () -> jdbcTemplate.queryForList("select id from registrations where id = ? for update", registrationId),
                2,
                () -> ticketService.checkIn(organizerId, eventId, new io.github.priyanarora.qeue.registrationservice.ticket.CheckInRequestDTO(ticketCode)).firstCheckIn()
        );

        assertThat(firstCheckIns).containsExactlyInAnyOrder(true, false);
        assertThat(outboxRows(registrationId, "CheckInCompleted")).isEqualTo(1);
    }

    @Test
    void checkInQueuedBehindCancelIsRejected() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, 5, 0, EventStatus.PUBLISHED);
        inventory.setOrganizerId(organizerId);
        inventoryRepository.saveAndFlush(inventory);
        UUID registrationId = UUID.fromString(registerAndReadId(eventId, attendeeId, "scan-cancel@example.com", "scan-cancel"));
        String ticketCode = readTicketCode(registrationId.toString(), attendeeId, "scan-cancel@example.com");

        // The test transaction plays a cancel that holds the event lock while the scan arrives.
        List<String> results = runWhileLocked(
                () -> {
                    lockEvent(eventId);
                    cancelRow(registrationId);
                },
                1,
                () -> {
                    try {
                        ticketService.checkIn(organizerId, eventId, new io.github.priyanarora.qeue.registrationservice.ticket.CheckInRequestDTO(ticketCode));
                        return "checked in";
                    } catch (ResponseStatusException ex) {
                        return ex.getStatusCode().value() + " " + ex.getReason();
                    }
                }
        );

        assertThat(results).containsExactly("409 Cancelled registrations cannot be checked in");
        assertThat(outboxRows(registrationId, "CheckInCompleted")).isZero();
    }

    @Test
    void projectionWaitsForConcurrentRegistrationInsteadOfFailing() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        String message = eventMessage("EventPublished", eventId, "Busy Lab", 10);

        // The test transaction plays a registration that took a seat and bumped @Version.
        runWhileLocked(
                () -> {
                    lockEvent(eventId);
                    jdbcTemplate.update("update event_inventory set confirmed_count = 1, version = version + 1 where event_id = ?", eventId);
                },
                1,
                () -> {
                    eventInventoryConsumer.consumeEventMessage(message, null);
                    return null;
                }
        );

        EventInventory projected = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(projected.getCapacity()).isEqualTo(10);
        assertThat(projected.getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void rejectsIdempotencyKeyReusedOnAnotherEvent() throws Exception {
        UUID firstEventId = UUID.randomUUID();
        UUID secondEventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(firstEventId, 5, 0, EventStatus.PUBLISHED));
        inventoryRepository.saveAndFlush(inventory(secondEventId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(firstEventId, attendeeId, "reused-key@example.com", "reused-key");

        mockMvc.perform(post("/api/events/{eventId}/registrations", secondEventId)
                        .headers(attendeeHeaders(attendeeId, "reused-key@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("reused-key")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Idempotency key was already used for another event"));
    }

    @Test
    void eventPublishedAfterEventCancelledIsIgnored() throws Exception {
        UUID eventId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventCancelled", eventId, "Late Publish Lab", 10), null);

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Late Publish Lab", 10), null);

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getEventStatus()).isEqualTo(EventStatus.CANCELLED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void unconfirmedRowStaysPendingAndHoldsBackLaterRowsUntilTheNextRun(boolean brokerThrows) throws Exception {
        brokerConfirms(true);
        while (outboxPublisher.publishPending() > 0) {
            // drain rows left by other tests so this row is the next one sent
        }
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 3, 0, EventStatus.PUBLISHED));
        UUID unconfirmed = UUID.fromString(registerAndReadId(eventId, UUID.randomUUID(), "rabbit-unconfirmed@example.com", "rabbit-unconfirmed"));
        UUID later = UUID.fromString(registerAndReadId(eventId, UUID.randomUUID(), "rabbit-later@example.com", "rabbit-later"));
        (brokerThrows ? doThrow(new AmqpConnectException(new ConnectException("broker down"))) : doAnswer(confirm(false)))
                .doAnswer(confirm(true))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(MessagePostProcessor.class), any(CorrelationData.class));

        outboxPublisher.publishPending();

        RegistrationOutboxMessage row = outboxMessage(unconfirmed, "RegistrationConfirmed").orElseThrow();
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(row.getPublishedAt()).isNull();
        assertThat(confirmedRowStatus(later)).as("later row must not overtake").isEqualTo(OutboxStatus.PENDING);

        outboxPublisher.publishPending();

        assertThat(confirmedRowStatus(unconfirmed)).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(confirmedRowStatus(later)).isEqualTo(OutboxStatus.PUBLISHED);
    }

    @Test
    void rejectsTooManyAnswersOutOfRangeRatingAndMissingSurveyAnswers() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        List<Map<String, Object>> fiftyOneAnswers = IntStream.range(0, 51)
                .mapToObj(i -> Map.<String, Object>of("questionId", UUID.randomUUID(), "answerText", "a"))
                .toList();

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "many-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("idempotencyKey", "many-answers", "answers", fiftyOneAnswers))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.answers").value("At most 50 answers are allowed"));

        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, UUID.randomUUID())
                        .headers(attendeeHeaders(UUID.randomUUID(), "many-survey-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", fiftyOneAnswers))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.answers").value("At most 50 answers are allowed"));

        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, UUID.randomUUID())
                        .headers(attendeeHeaders(UUID.randomUUID(), "rating@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", List.of(Map.of("questionId", UUID.randomUUID(), "ratingValue", 6))))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['answers[0].ratingValue']").value("Rating must be between 1 and 5"));

        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, UUID.randomUUID())
                        .headers(attendeeHeaders(UUID.randomUUID(), "no-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.answers").value("Answers are required"));
    }

    @Test
    void nullAnswerElementsAreBadRequestsNotServerErrors() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        List<Map<String, Object>> nullAnswer = Collections.singletonList(null);

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("idempotencyKey", UUID.randomUUID().toString(), "answers", nullAnswer))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['answers[0]']").value("Answer cannot be null"));

        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "survey-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", nullAnswer))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields['answers[0]']").value("Answer cannot be null"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void blankOptionalAnswerRoundTripsAsNull_CAP22(String answerText) throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Blank Answer Lab", 10, Map.of(
                "organizerId", organizerId,
                "registrationQuestions", List.of(Map.of("questionId", questionId, "required", false)))), null);
        Map<String, Object> answer = new HashMap<>();
        answer.put("questionId", questionId);
        answer.put("answerText", answerText);

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, "blank-answer@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "idempotencyKey", UUID.randomUUID().toString(), "answers", List.of(answer)))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/me/registrations")
                        .headers(attendeeHeaders(attendeeId, "blank-answer@example.com")))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(jsonPath("$[0].answers[0].answerText").value(nullValue()));
        assertThat(jdbcTemplate.queryForList("select answer_text from registration_answers where question_id = ?", String.class, questionId))
                .containsExactly((String) null);
        String csv = mockMvc.perform(get("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(csv).contains(questionId + "=").doesNotContain(questionId + "=null");
    }

    @Test
    void csvExportNeutralisesFormulaCells() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, 5, 0, EventStatus.PUBLISHED);
        inventory.setOrganizerId(organizerId);
        inventoryRepository.saveAndFlush(inventory);
        registerAndReadId(eventId, UUID.randomUUID(), "=HYPERLINK(1)@example.com", "formula-email");

        String csv = mockMvc.perform(get("/api/organizer/events/{eventId}/registrations/export.csv", eventId)
                        .headers(organizerHeaders(organizerId)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(csv).contains("\"'=HYPERLINK(1)@example.com\"").doesNotContain("\"=HYPERLINK");
    }

    @Test
    void answersMustBeTheEventsQuestionsAndCoverEveryRequiredOne() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID requiredId = UUID.randomUUID();
        UUID optionalId = UUID.randomUUID();
        UUID otherEventQuestionId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Questions Lab", 10, Map.of(
                "registrationQuestions", List.of(Map.of("questionId", requiredId, "required", true), Map.of("questionId", optionalId, "required", false)))), null);
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", UUID.randomUUID(), "Other Lab", 10, Map.of(
                "registrationQuestions", List.of(Map.of("questionId", otherEventQuestionId, "required", false)))), null);

        assertBadRequest(register(eventId, List.of(Map.of("questionId", optionalId, "answerText", "Tea"))),
                "Every required question needs an answer");
        assertBadRequest(register(eventId, List.of(Map.of("questionId", requiredId, "answerText", "  "))),
                "Every required question needs an answer");
        assertBadRequest(register(eventId, List.of(
                Map.of("questionId", requiredId, "answerText", "Vegan"),
                Map.of("questionId", otherEventQuestionId, "answerText", "x"))), "Question does not belong to this event");
        assertThat(register(eventId, List.of(Map.of("questionId", requiredId, "answerText", "Vegan"))).getStatus()).isEqualTo(201);
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void surveyAnswersMustBeTheSurveysQuestionsCoverRequiredOnesAndMatchTheirType() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID ratingId = UUID.randomUUID();
        UUID commentId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, attendeeId, "survey-answers@example.com", "survey-answers");
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId, List.of(
                surveyQuestion(ratingId, true, "RATING_1_TO_5"), surveyQuestion(commentId, false, "TEXT"))), null);

        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(Map.of("questionId", commentId, "answerText", "Great"))),
                "Every required question needs an answer");
        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(
                Map.of("questionId", ratingId, "ratingValue", 5),
                Map.of("questionId", UUID.randomUUID(), "answerText", "x"))), "Question does not belong to this survey");
        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(
                Map.of("questionId", ratingId, "ratingValue", 5),
                Map.of("questionId", ratingId, "ratingValue", 4))), "Each question can be answered only once");
        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(Map.of("questionId", ratingId, "answerText", "5"))),
                "Answer does not match the question type");
        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(
                Map.of("questionId", ratingId, "ratingValue", 5),
                Map.of("questionId", commentId, "ratingValue", 4))), "Answer does not match the question type");
        assertThat(submitSurvey(eventId, surveyId, attendeeId, List.of(
                Map.of("questionId", ratingId, "ratingValue", 5),
                Map.of("questionId", commentId, "answerText", "Great"))).getStatus()).isEqualTo(201);
    }

    @Test
    void registrationClosesOnceTheEventHasStarted() throws Exception {
        UUID eventId = UUID.randomUUID();
        EventInventory inventory = inventory(eventId, 5, 0, EventStatus.PUBLISHED);
        inventory.setStartsAt(Instant.now().minusSeconds(60));
        inventoryRepository.saveAndFlush(inventory);

        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "late@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("late-" + eventId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Registration is closed"));
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
    }

    @Test
    void eventPublishedWithoutQuestionRequiredFlagIsRejectedNotDefaulted() throws Exception {
        UUID eventId = UUID.randomUUID();
        String message = eventMessage("EventPublished", eventId, "Malformed Lab", 10, Map.of(
                "registrationQuestions", List.of(Map.of("questionId", UUID.randomUUID()))));

        assertThatThrownBy(() -> eventInventoryConsumer.consumeEventMessage(message, null))
                .isInstanceOf(ConstraintViolationException.class)
                .hasMessageContaining("registrationQuestions[0].required: must not be null");
        assertThat(inventoryRepository.findById(eventId)).isEmpty();
    }

    @Test
    void surveyPublishedWithoutQuestionsIsRejected() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        String message = objectMapper.writeValueAsString(Map.of(
                "eventType", "SurveyPublished", "eventId", eventId, "surveyId", UUID.randomUUID()));

        assertThatThrownBy(() -> eventInventoryConsumer.consumeEventMessage(message, null))
                .isInstanceOf(ConstraintViolationException.class)
                .hasMessageContaining("questions: must not be null");
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getActiveSurveyId()).isNull();
    }

    @Test
    void surveyIdMustBeTheLatestSurveyPublished() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID firstSurveyId = UUID.randomUUID();
        UUID secondSurveyId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, attendeeId, "active-survey@example.com", "active-survey");
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, firstSurveyId, List.of()), null);
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, secondSurveyId, List.of()), null);
        String body = objectMapper.writeValueAsString(Map.of("answers", List.of()));

        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, UUID.randomUUID())
                        .headers(attendeeHeaders(attendeeId, "active-survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Survey not found"));
        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, firstSurveyId)
                        .headers(attendeeHeaders(attendeeId, "active-survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, secondSurveyId)
                        .headers(attendeeHeaders(attendeeId, "active-survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    @Test
    void requestIdFromTheGatewayReachesTheOutboxRowAndTheMessageHeader() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 2, 0, EventStatus.PUBLISHED));

        String response = mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "traced@example.com"))
                        .header("X-Request-ID", "req-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest("traced-" + eventId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        UUID registrationId = UUID.fromString(objectMapper.readTree(response).get("registrationId").asText());
        RegistrationOutboxMessage row = outboxMessage(registrationId, "RegistrationConfirmed").orElseThrow();
        assertThat(row.getRequestId()).isEqualTo("req-123");
        brokerConfirms(true);
        outboxPublisher.publishPending();
        ArgumentCaptor<MessagePostProcessor> sent = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate).convertAndSend(eq("qeue.events"), eq("registration.confirmed.v1"), eq(row.getPayloadJson()),
                sent.capture(), any(CorrelationData.class));
        Message message = sent.getValue().postProcessMessage(new Message(new byte[0], new MessageProperties()));
        assertThat(message.getMessageProperties().getHeaders()).containsEntry("X-Request-ID", "req-123");
    }

    @Test
    void requestIdOnAnInboundMessageTagsTheOutboxRowsItCausesAndIsClearedAfterwards() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        UUID registrationId = registrationService.register(eventId, UUID.randomUUID(), "inbound-trace@example.com", "Inbound Trace",
                new RegistrationRequestDTO("inbound-trace", null, List.of())).registrationId();

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventCancelled", eventId, "Traced Cascade", 5), "req-cascade");

        assertThat(outboxMessage(registrationId, "RegistrationCancelled").orElseThrow().getRequestId())
                .isEqualTo("req-cascade");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void publisherSendsRowsInInsertOrderEvenWhenCreatedAtDisagrees() {
        brokerConfirms(true);
        while (outboxPublisher.publishPending() > 0) {
            // drain rows left by other tests so only these two are sent below
        }
        clearInvocations(rabbitTemplate);
        outboxRepository.saveAndFlush(outboxRow("first", Instant.now()));
        outboxRepository.saveAndFlush(outboxRow("second", Instant.now().minusSeconds(60)));

        outboxPublisher.publishPending();

        ArgumentCaptor<Object> payloads = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate, times(2)).convertAndSend(anyString(), anyString(), payloads.capture(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        assertThat(payloads.getAllValues()).containsExactly("first", "second");
    }

    @Test
    void publisherDrainsABacklogLargerThanOneBatchInOneRun() {
        brokerConfirms(true);
        while (outboxPublisher.publishPending() > 0) {
            // drain rows left by other tests so the count below is exact
        }
        List<RegistrationOutboxMessage> backlog = IntStream.range(0, 101)
                .mapToObj(i -> outboxRow("row-" + i, Instant.now()))
                .toList();
        outboxRepository.saveAll(backlog);

        assertThat(outboxPublisher.publishPending()).isEqualTo(101);

        assertThat(outboxRepository.findAllById(backlog.stream().map(RegistrationOutboxMessage::getId).toList()))
                .extracting(RegistrationOutboxMessage::getStatus).containsOnly(OutboxStatus.PUBLISHED);
    }

    @Test
    void readinessChecksDatabaseAndBrokerButLivenessChecksNeither() {
        assertThat(healthGroups.get("readiness").isMember("db")).isTrue();
        assertThat(healthGroups.get("readiness").isMember("rabbit")).isTrue();
        assertThat(healthGroups.get("liveness").isMember("db")).isFalse();
    }

    @Test
    void eventCancelledCancelsConfirmedRegistrationsOnceWithReason() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID leaverId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "General", 5));
        UUID first = registrationService.register(eventId, UUID.randomUUID(), "cascade-one@example.com", "Cascade One",
                new RegistrationRequestDTO("cascade-one", typeId, List.of())).registrationId();
        UUID second = registrationService.register(eventId, UUID.randomUUID(), "cascade-two@example.com", "Cascade Two",
                new RegistrationRequestDTO("cascade-two", typeId, List.of())).registrationId();
        UUID leaver = registrationService.register(eventId, leaverId, "cascade-leaver@example.com", "Cascade Leaver",
                new RegistrationRequestDTO("cascade-leaver", typeId, List.of())).registrationId();
        registrationService.cancel(leaver, leaverId);
        assertThat(analyticsRepository.countConfirmedByType(eventId))
                .containsExactly(new TypeCount("General", 2));
        String cancelled = eventMessage("EventCancelled", eventId, "Cascade Lab", 5);

        eventInventoryConsumer.consumeEventMessage(cancelled, null);
        eventInventoryConsumer.consumeEventMessage(cancelled, null);

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
        assertThat(typeInventoryRepository.findById(typeId).orElseThrow().getConfirmedCount()).isZero();
        for (UUID registrationId : List.of(first, second)) {
            Registration registration = registrationRepository.findById(registrationId).orElseThrow();
            assertThat(registration.getStatus()).isEqualTo(RegistrationStatus.CANCELLED);
            assertThat(registration.getCancelledAt()).isNotNull();
            assertThat(outboxRows(registrationId, "RegistrationCancelled")).isEqualTo(1);
            String payload = outboxMessage(registrationId, "RegistrationCancelled").orElseThrow().getPayloadJson();
            assertThat(objectMapper.readTree(payload).get("reason").asText()).isEqualTo("EVENT_CANCELLED");
        }
        String leaverPayload = outboxMessage(leaver, "RegistrationCancelled").orElseThrow().getPayloadJson();
        assertThat(objectMapper.readTree(leaverPayload).get("reason").asText()).isEqualTo("ATTENDEE");
    }

    @Test
    void lockWaitPastTimeoutGivesServiceUnavailable() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));

        try (var executor = Executors.newSingleThreadExecutor()) {
            int status = transactionTemplate.execute(tx -> {
                lockEvent(eventId);
                Future<Integer> attempt = executor.submit(() -> mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                                .headers(attendeeHeaders(UUID.randomUUID(), "lock-timeout@example.com"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(registrationRequest("lock-timeout")))
                        .andReturn()
                        .getResponse()
                        .getStatus());
                try {
                    return attempt.get(15, TimeUnit.SECONDS);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            assertThat(status).isEqualTo(503);
        }
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
    }

    @Test
    void ticketCodeHashIsUnique() {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, 5, 0, EventStatus.PUBLISHED));
        Registration first = registration(eventId, UUID.randomUUID(), "hash-one");
        first.setTicketCodeHash("same-hash");
        registrationRepository.saveAndFlush(first);
        Registration second = registration(eventId, UUID.randomUUID(), "hash-two");
        second.setTicketCodeHash("same-hash");

        assertThatThrownBy(() -> registrationRepository.saveAndFlush(second)).isInstanceOf(DataIntegrityViolationException.class);
    }

    private String readTicketCode(String registrationId, UUID attendeeId, String email) throws Exception {
        String response = mockMvc.perform(get("/api/me/registrations/{registrationId}/ticket", registrationId)
                        .headers(attendeeHeaders(attendeeId, email)))
                .andExpect(status().isOk())
                .andExpect(MATCHES_CONTRACT)
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).get("ticketCode").asText();
    }

    /** Runs the task on {@code threads} threads that all queue behind locks taken here, then commits and releases them. */
    private <T> List<T> runWhileLocked(Runnable lock, int threads, Callable<T> task) throws Exception {
        try (var executor = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = new ArrayList<>();
            transactionTemplate.executeWithoutResult(status -> {
                lock.run();
                for (int i = 0; i < threads; i++) {
                    futures.add(executor.submit(task));
                }
                awaitLockWaiters(threads);
            });
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(10, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    private void lockEvent(UUID eventId) {
        jdbcTemplate.queryForList("select event_id from event_inventory where event_id = ? for update", eventId);
    }

    private void cancelRow(UUID registrationId) {
        jdbcTemplate.update("update registrations set status = 'CANCELLED', version = version + 1 where id = ?", registrationId);
    }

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

    private Optional<RegistrationOutboxMessage> outboxMessage(UUID aggregateId, String eventType) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getAggregateId().equals(aggregateId) && row.getEventType().equals(eventType))
                .findFirst();
    }

    private long outboxRows(UUID aggregateId, String eventType) {
        return outboxRepository.findAll().stream()
                .filter(message -> message.getAggregateId().equals(aggregateId) && message.getEventType().equals(eventType))
                .count();
    }

    private void brokerConfirms(boolean ack) {
        doAnswer(confirm(ack))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    private static Answer<Void> confirm(boolean ack) {
        return invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().complete(new CorrelationData.Confirm(ack, ack ? null : "nack"));
            return null;
        };
    }

    private RegistrationOutboxMessage outboxRow(String payload, Instant createdAt) {
        RegistrationOutboxMessage row = new RegistrationOutboxMessage();
        row.setAggregateId(UUID.randomUUID());
        row.setEventType("RegistrationConfirmed");
        row.setRoutingKey("registration.confirmed.v1");
        row.setPayloadJson(payload);
        row.setStatus(OutboxStatus.PENDING);
        row.setCreatedAt(createdAt);
        return row;
    }

    private OutboxStatus confirmedRowStatus(UUID registrationId) {
        return outboxMessage(registrationId, "RegistrationConfirmed").orElseThrow().getStatus();
    }

    private boolean tryRegister(UUID eventId, UUID attendeeId, String email, String idempotencyKey) {
        try {
            registrationService.register(eventId, attendeeId, email, email, new RegistrationRequestDTO(idempotencyKey, null, List.of()));
            return true;
        } catch (ResponseStatusException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            return false;
        }
    }

    private boolean tryRegister(UUID eventId, UUID attendeeId, String email, String idempotencyKey, UUID registrationTypeId) {
        try {
            registrationService.register(eventId, attendeeId, email, email, new RegistrationRequestDTO(idempotencyKey, registrationTypeId, List.of()));
            return true;
        } catch (ResponseStatusException ex) {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            return false;
        }
    }

    private org.springframework.http.HttpHeaders attendeeHeaders(UUID attendeeId, String attendeeEmail) {
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.add("X-User-Id", attendeeId.toString());
        headers.add("X-User-Email", attendeeEmail);
        headers.add("X-User-Name", URLEncoder.encode(ATTENDEE_NAME, StandardCharsets.UTF_8));
        headers.add("X-User-Role", "ATTENDEE");
        return headers;
    }

    private org.springframework.http.HttpHeaders organizerHeaders(UUID organizerId) {
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.add("X-User-Id", organizerId.toString());
        headers.add("X-User-Email", organizerId + "@example.com");
        headers.add("X-User-Name", "Organizer");
        headers.add("X-User-Role", "ORGANIZER");
        return headers;
    }

    private String registrationRequest(String idempotencyKey) throws Exception {
        return objectMapper.writeValueAsString(Map.of("idempotencyKey", idempotencyKey));
    }

    private String eventMessage(String eventType, UUID eventId, String title, int capacity) throws Exception {
        return eventMessage(eventType, eventId, title, capacity, Map.of());
    }

    private String eventMessage(String eventType, UUID eventId, String title, int capacity, Map<String, Object> extra) throws Exception {
        Map<String, Object> message = new HashMap<>(Map.of(
                "eventType", eventType,
                "eventId", eventId,
                "organizerId", UUID.randomUUID(),
                "title", title,
                "startsAt", Instant.now().plusSeconds(86400),
                "venueName", "Test Hall",
                "timezone", "UTC",
                "capacity", capacity
        ));
        message.put("registrationTypes", List.of());
        message.put("registrationQuestions", List.of());
        message.putAll(extra);
        return objectMapper.writeValueAsString(message);
    }

    private String surveyMessage(UUID eventId, UUID surveyId, List<Map<String, Object>> questions) throws Exception {
        return objectMapper.writeValueAsString(Map.of("eventType", "SurveyPublished", "eventId", eventId, "surveyId", surveyId, "questions", questions));
    }

    private Map<String, Object> surveyQuestion(UUID questionId, boolean required, String questionType) {
        return Map.of("questionId", questionId, "required", required, "questionType", questionType);
    }

    private MockHttpServletResponse submitSurvey(UUID eventId, UUID surveyId, UUID attendeeId, List<Map<String, Object>> answers) throws Exception {
        return mockMvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "survey-answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", answers))))
                .andReturn()
                .getResponse();
    }

    private MockHttpServletResponse register(UUID eventId, List<Map<String, Object>> answers) throws Exception {
        return mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "answers@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("idempotencyKey", UUID.randomUUID().toString(), "answers", answers))))
                .andReturn()
                .getResponse();
    }

    private void assertBadRequest(MockHttpServletResponse response, String detail) throws Exception {
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(objectMapper.readTree(response.getContentAsString()).get("detail").asText()).isEqualTo(detail);
    }

    private String registerAndReadId(UUID eventId, UUID attendeeId, String email, String idempotencyKey) throws Exception {
        String response = mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, email))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationRequest(idempotencyKey)))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT)
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).get("registrationId").asText();
    }

    private void register(UUID eventId, UUID attendeeId, String email, String idempotencyKey, List<Map<String, Object>> answers) throws Exception {
        mockMvc.perform(post("/api/events/{eventId}/registrations", eventId)
                        .headers(attendeeHeaders(attendeeId, email))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "idempotencyKey", idempotencyKey,
                                "answers", answers
                        ))))
                .andExpect(status().isCreated())
                .andExpect(MATCHES_CONTRACT);
    }

    private EventInventory inventory(UUID eventId, int capacity, int confirmedCount, EventStatus status) {
        EventInventory inventory = new EventInventory();
        inventory.setEventId(eventId);
        inventory.setTitle("Inventory " + eventId);
        inventory.setOrganizerId(UUID.randomUUID());
        inventory.setStartsAt(Instant.now().plusSeconds(86400));
        inventory.setVenueName("Test Hall");
        inventory.setTimezone("UTC");
        inventory.setCapacity(capacity);
        inventory.setConfirmedCount(confirmedCount);
        inventory.setEventStatus(status);
        return inventory;
    }

    private Registration registration(UUID eventId, UUID attendeeId, String idempotencyKey) {
        Registration registration = new Registration();
        registration.setEventId(eventId);
        registration.setAttendeeId(attendeeId);
        registration.setAttendeeEmail(attendeeId + "@example.com");
        registration.setAttendeeDisplayNameSnapshot(attendeeId + "@example.com");
        registration.setStatus(RegistrationStatus.CONFIRMED);
        registration.setCheckInStatus(CheckInStatus.NOT_CHECKED_IN);
        registration.setIdempotencyKey(idempotencyKey);
        registration.setCreatedAt(Instant.now());
        return registration;
    }

    private RegistrationTypeInventory typeInventory(UUID eventId, UUID typeId, String name, int capacity) {
        RegistrationTypeInventory inventory = new RegistrationTypeInventory();
        inventory.setRegistrationTypeId(typeId);
        inventory.setEventId(eventId);
        inventory.setName(name);
        inventory.setCapacity(capacity);
        inventory.setConfirmedCount(0);
        inventory.setActive(true);
        return inventory;
    }
}
