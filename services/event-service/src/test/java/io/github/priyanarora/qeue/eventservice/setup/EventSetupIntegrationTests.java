package io.github.priyanarora.qeue.eventservice.setup;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;
import io.github.priyanarora.qeue.eventservice.event.QuestionType;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxMessage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class EventSetupIntegrationTests extends EventIntegrationTest {
    @Test
    void listOrganizerRegistrationQuestionsShowsDraftQuestions_ERR8() throws Exception {
        UUID eventId = createDraftEvent("Organizer Questions " + UUID.randomUUID(), 20).id();
        createQuestion(eventId, true);

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registration-questions", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.length()", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$[0].questionText", value -> assertThat(value).isEqualTo("Dietary restrictions?"))
                .hasPathSatisfying("$[0].required", value -> assertThat(value).isEqualTo(true));
    }

    @Test
    void listOrganizerRegistrationTypesShowsDraftTypes_ERR8() throws Exception {
        DraftEvent event = createDraftEvent("Organizer Types " + UUID.randomUUID(), 20);
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-types", event.id())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody("registration-types", event.startsAt()))))
                .hasStatus(HttpStatus.CREATED);

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registration-types", event.id())
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.length()", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$[0].name", value -> assertThat(value).isEqualTo("Student"))
                .hasPathSatisfying("$[0].capacity", value -> assertThat(value).isEqualTo(10));
    }

    @Test
    void organizerCanConfigureQuestionsTypesSpeakersSessionsAndSurveys() throws Exception {
        DraftEvent eventResponse = createDraftEvent("Setup Flow " + UUID.randomUUID(), 40);
        UUID eventId = eventResponse.id();
        Instant eventStart = eventResponse.startsAt();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-questions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "questionText", "Dietary restrictions?",
                                "questionType", "TEXT",
                                "required", true,
                                "sortOrder", 1,
                                "active", true
                        )))))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.required", value -> assertThat(value).isEqualTo(true));

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-types", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Student",
                                "description", "Student attendee",
                                "capacity", 10,
                                "active", true,
                                "sortOrder", 1
                        )))))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.name", value -> assertThat(value).isEqualTo("Student"));

        String speakerResponse = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/speakers", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Ada Lovelace",
                                "title", "Speaker",
                                "organization", "Analytical Engines",
                                "bio", "Computing pioneer",
                                "photoUrl", ""
                        )))))
                .hasStatus(HttpStatus.CREATED)
                .satisfies(result -> assertThat(result).bodyJson()
                        .hasPathSatisfying("$.name", value -> assertThat(value).isEqualTo("Ada Lovelace")))
                .actual().getResponse().getContentAsString();
        String speakerId = objectMapper.readTree(speakerResponse).get("id").asText();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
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
                        )))))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.speakers[0].name", value -> assertThat(value).isEqualTo("Ada Lovelace"));

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/surveys", eventId)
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
                        )))))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.questions[0].questionText", value -> assertThat(value).isEqualTo("How was it?"));

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk();

        assertThat(mvc.perform(get("/api/events/{eventId}/registration-questions", eventId)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[0].questionText", value -> assertThat(value).isEqualTo("Dietary restrictions?"));
        assertThat(mvc.perform(get("/api/events/{eventId}/registration-types", eventId)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[0].name", value -> assertThat(value).isEqualTo("Student"));
        assertThat(mvc.perform(get("/api/events/{eventId}/sessions", eventId)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[0].title", value -> assertThat(value).isEqualTo("Opening Session"));
        assertThat(mvc.perform(get("/api/events/{eventId}/surveys/active", eventId)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo("Post-event feedback"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"registration-questions", "registration-types"})
    void removedSetupItemIsGoneFromThePublishedEvent(String resource) throws Exception {
        DraftEvent created = createDraftEvent("Remove " + resource + " " + UUID.randomUUID(), 20);
        String itemId = createSetupItem(created, resource);
        ObjectNode inactive = (ObjectNode) objectMapper.readTree(setupBody(resource, created.startsAt()));
        inactive.put("active", false);

        // Questions and types are deactivated through their update.
        assertThat(mvc.perform(put("/api/organizer/events/{eventId}/" + resource + "/{itemId}", created.id(), itemId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(inactive))))
                .hasStatusOk();
        publish(created.id());

        assertPublicListIsEmpty(created.id(), resource);
    }

    @Test
    void removedSessionIsGoneFromThePublishedEvent() throws Exception {
        DraftEvent created = createDraftEvent("Remove sessions " + UUID.randomUUID(), 20);
        String sessionId = createSetupItem(created, "sessions");

        assertThat(mvc.perform(delete("/api/organizer/events/{eventId}/sessions/{itemId}", created.id(), sessionId)
                        .headers(organizerHeaders())))
                .hasStatus(HttpStatus.NO_CONTENT);
        publish(created.id());

        assertPublicListIsEmpty(created.id(), "sessions");
    }

    private String createSetupItem(DraftEvent created, String resource) throws Exception {
        String itemResponse = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/" + resource, created.id())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody(resource, created.startsAt()))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(itemResponse).get("id").asText();
    }

    private void assertPublicListIsEmpty(UUID eventId, String resource) {
        assertThat(mvc.perform(get("/api/events/{eventId}/" + resource, eventId)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.length()", value -> assertThat(value).isEqualTo(0));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("setupItemsWithoutActiveFlag")
    void rejectsSetupItemWithoutActiveFlag(String setupPath, Map<String, Object> body) throws Exception {
        UUID eventId = createDraftEvent("Missing Active " + UUID.randomUUID(), 20).id();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/" + setupPath, eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.active", value -> assertThat(value).isEqualTo("Active is required"));
    }

    static Stream<Arguments> setupItemsWithoutActiveFlag() {
        return Stream.of(
                Arguments.of("registration-types", Map.of(
                        "name", "Student", "description", "Student attendee", "capacity", 10, "sortOrder", 1)),
                Arguments.of("registration-questions", Map.of(
                        "questionText", "Dietary restrictions?", "questionType", "TEXT", "required", true,
                        "sortOrder", 1)));
    }

    @Test
    void registrationQuestionsAreFrozenAfterPublish() throws Exception {
        UUID eventId = createDraftEvent("Frozen Questions " + UUID.randomUUID(), 20).id();
        String questionId = createQuestion(eventId, false);
        publish(eventId);

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-questions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest(true))))
                .hasStatus(HttpStatus.CONFLICT);
        String questionPath = "/api/organizer/events/{eventId}/registration-questions/{questionId}";

        assertThat(mvc.perform(put(questionPath, eventId, questionId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionRequest(true))))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(mvc.perform(get("/api/events/{eventId}/registration-questions", eventId)))
                .bodyJson()
                .hasPathSatisfying("$.length()", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$[0].required", value -> assertThat(value).isEqualTo(false));
    }

    @Test
    void publishWaitsForAnInFlightQuestionAndCarriesIt() throws Exception {
        UUID eventId = createDraftEvent("Racing Question " + UUID.randomUUID(), 20).id();
        AtomicReference<UUID> questionId = new AtomicReference<>();

        lockRaces().runWhileLocked(
                () -> questionId.set(setupService.createQuestion(ORGANIZER_ID, eventId,
                        new RegistrationQuestionRequestDTO("Dietary restrictions?", QuestionType.TEXT, true, 1, true))
                        .id()),
                1,
                () -> {
                    publish(eventId);
                    return eventId;
                });

        EventOutboxMessage eventPublished = outboxMessage(eventId, "EventPublished").orElseThrow();
        assertThat(objectMapper.readTree(eventPublished.getPayloadJson()).get("registrationQuestions"))
                .isEqualTo(objectMapper.readTree("[{\"questionId\":\"" + questionId.get()
                        + "\",\"required\":true,\"questionType\":\"TEXT\"}]"));
    }

    @ParameterizedTest(name = "{0} {3}")
    @MethodSource("invalidSetupFields")
    void rejectsOversizedListsMissingRequiredFlagsAndNonHttpsUrls(
            String resource,
            HttpMethod method,
            String subPath,
            String field,
            Object value,
            String errorField) throws Exception {
        DraftEvent created = createDraftEvent("Invalid " + resource + " " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        Map<String, Object> body = new HashMap<>(objectMapper.readValue(
                setupBody(resource, created.startsAt()), Map.class));
        body.put(field, value);

        assertThat(mvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPath("$.fields['" + errorField + "']");
    }

    @ParameterizedTest(name = "{0} {4}")
    @MethodSource("singleLineSetupFields")
    void setupTextRejectsControlCharacters_EVT1(String resource, HttpMethod method, String subPath,
                                                String field, String errorField, Object value) throws Exception {
        DraftEvent created = createDraftEvent("Single line " + resource + " " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        Map<String, Object> body = new HashMap<>(objectMapper.readValue(
                setupBody(resource, created.startsAt()), Map.class));
        body.put(field, value);

        assertThat(mvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPath("$.fields['" + errorField + "']");
    }

    static Stream<Arguments> singleLineSetupFields() {
        String twoLines = "Line\nbreak";
        Map<String, Object> twoLineQuestion = new HashMap<>(SURVEY_QUESTION);
        twoLineQuestion.put("questionText", twoLines);
        return Stream.of(
                eventRow("category", "category", twoLines),
                eventRow("venueName", "venueName", twoLines),
                eventRow("venueCity", "venueCity", twoLines),
                eventRow("venueAddress", "venueAddress", twoLines),
                setupRow("registration-types", "name", "name", twoLines),
                setupRow("registration-questions", "questionText", "questionText", twoLines),
                setupRow("speakers", "name", "name", twoLines),
                setupRow("speakers", "title", "title", twoLines),
                setupRow("speakers", "organization", "organization", twoLines),
                setupRow("sessions", "title", "title", twoLines),
                setupRow("sessions", "roomName", "roomName", twoLines),
                setupRow("surveys", "title", "title", twoLines),
                setupRow("surveys", "questions", "questions[0].questionText", List.of(twoLineQuestion))
        );
    }

    static Stream<Arguments> invalidSetupFields() {
        Map<String, Object> questionWithoutRequired = new HashMap<>(SURVEY_QUESTION);
        questionWithoutRequired.remove("required");
        return Stream.of(
                setupRow("registration-questions", "required", null, "required"),
                setupRow("surveys", "questions", Collections.nCopies(51, SURVEY_QUESTION), "questions"),
                setupRow("surveys", "questions", List.of(questionWithoutRequired), "questions[0].required"),
                setupRow("surveys", "questions", null, "questions"),
                setupRow("surveys", "questions", List.of(), "questions"),
                setupRow("surveys", "questions", Collections.singletonList(null), "questions[0]"),
                setupRow("sessions", "speakerIds", Stream.generate(UUID::randomUUID).limit(51).toList(), "speakerIds"),
                setupRow("sessions", "speakerIds", Collections.singletonList(null), "speakerIds[0]"),
                setupRow("speakers", "photoUrl", "javascript:alert(1)", "photoUrl"),
                eventRow("bannerImageUrl", "http://example.com/banner.png", "bannerImageUrl")
        );
    }

    // The event itself is changed with PUT on its own path. A setup item is created with POST on its sub-path.
    private static Arguments eventRow(Object... row) {
        return Arguments.of(Stream.concat(Stream.of("", HttpMethod.PUT, ""), Stream.of(row)).toArray());
    }

    private static Arguments setupRow(String resource, Object... row) {
        Stream<Object> head = Stream.of(resource, HttpMethod.POST, "/" + resource);
        return Arguments.of(Stream.concat(head, Stream.of(row)).toArray());
    }
}
