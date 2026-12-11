package io.github.priyanarora.qeue.eventservice.outbox;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class EventOutboxIntegrationTests extends EventIntegrationTest {
    @Test
    void eventPublishedCarriesActiveQuestionsAndAnnouncesDraftActiveSurveyAfterIt() throws Exception {
        UUID eventId = createDraftEvent("Published Setup " + UUID.randomUUID(), 20).id();
        String questionId = createQuestion(eventId, true);
        JsonNode survey = createSurvey(eventId);

        publish(eventId);

        EventOutboxMessage eventPublished = outboxMessage(eventId, "EventPublished").orElseThrow();
        assertThat(objectMapper.readTree(eventPublished.getPayloadJson()).get("registrationQuestions"))
                .isEqualTo(objectMapper.readTree("[{\"questionId\":\"" + questionId
                        + "\",\"required\":true,\"questionType\":\"TEXT\"}]"));
        EventOutboxMessage surveyPublished = outboxMessage(eventId, "SurveyPublished").orElseThrow();
        assertThat(surveyPublished.getRoutingKey()).isEqualTo(EventMessage.SURVEY_PUBLISHED.routingKey());
        JsonNode surveyPayload = objectMapper.readTree(surveyPublished.getPayloadJson());
        assertThat(surveyPayload.get("surveyId").asText()).isEqualTo(survey.get("id").asText());
        assertThat(surveyPayload.get("questions")).isEqualTo(objectMapper.readTree(
                "[{\"questionId\":\"" + survey.at("/questions/0/id").asText()
                        + "\",\"required\":true,\"questionType\":\"RATING_1_TO_5\"}]"));
        assertThat(surveyPublished.getSeq()).isGreaterThan(eventPublished.getSeq());
    }

    @Test
    void eventPublishedLeavesOutInactiveQuestionsAndTypes_CAP16() throws Exception {
        UUID eventId = createDraftEvent("Active Only " + UUID.randomUUID(), 20).id();
        String activeQuestion = createQuestion(eventId, true);
        String inactiveQuestion = createQuestion(eventId, true);
        String activeType = createType(eventId);
        String inactiveType = createType(eventId);
        deactivate(eventId, "registration-questions/" + inactiveQuestion, questionRequestBody(false));
        deactivate(eventId, "registration-types/" + inactiveType, typeRequestBody(false));

        publish(eventId);

        JsonNode payload = objectMapper.readTree(outboxMessage(eventId, "EventPublished").orElseThrow()
                .getPayloadJson());
        assertThat(payload.get("registrationQuestions").valueStream().map(question -> question.get("questionId")
                .asText())).containsExactly(activeQuestion);
        assertThat(payload.get("registrationTypes").valueStream().map(type -> type.get("registrationTypeId")
                .asText())).containsExactly(activeType);
    }

    @Test
    void eventPublishedPayloadMatchesAsyncApi_OUT16() throws Exception {
        DraftEvent draft = createDraftEvent("Contract Published " + UUID.randomUUID(), 20);
        UUID eventId = draft.id();
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-types", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody("registration-types", Instant.now()))))
                .hasStatus(HttpStatus.CREATED);
        String text = createTypedQuestion(eventId, "TEXT", true);
        String longText = createTypedQuestion(eventId, "LONG_TEXT", true);
        String yesNo = createTypedQuestion(eventId, "YES_NO", true);
        String rating = createTypedQuestion(eventId, "RATING_1_TO_5", true);
        createTypedQuestion(eventId, "TEXT", false);

        publish(eventId);

        String payload = outboxMessage(eventId, "EventPublished").orElseThrow().getPayloadJson();
        AsyncApiContract.assertPayloadMatches("EventPublished", payload);
        assertThat(Instant.parse(objectMapper.readTree(payload).get("endsAt").asText()))
                .isCloseTo(draft.endsAt(), within(1, ChronoUnit.MILLIS));
        assertThat(objectMapper.readTree(payload).get("registrationQuestions").valueStream()
                .map(question -> question.get("questionId").asText() + " " + question.get("questionType").asText()))
                .containsExactlyInAnyOrder(text + " TEXT", longText + " LONG_TEXT", yesNo + " YES_NO",
                        rating + " RATING_1_TO_5");
    }

    @Test
    void eventCancelledPayloadMatchesAsyncApi_OUT16() throws Exception {
        UUID eventId = createDraftEvent("Contract Cancelled " + UUID.randomUUID(), 20).id();
        publish(eventId);
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId).headers(organizerHeaders())))
                .hasStatusOk();

        String payload = outboxMessage(eventId, "EventCancelled").orElseThrow().getPayloadJson();

        AsyncApiContract.assertPayloadMatches("EventCancelled", payload);
        assertThat(objectMapper.readTree(payload).get("eventId").asText()).isEqualTo(eventId.toString());
    }

    @Test
    void surveyPublishedPayloadMatchesAsyncApi_OUT16() throws Exception {
        UUID eventId = createDraftEvent("Contract Survey " + UUID.randomUUID(), 20).id();
        createSurvey(eventId);

        publish(eventId);

        AsyncApiContract.assertPayloadMatches("SurveyPublished",
                outboxMessage(eventId, "SurveyPublished").orElseThrow().getPayloadJson());
    }

    private String createType(UUID eventId) throws Exception {
        String response = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-types", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(typeRequestBody(true))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    private void deactivate(UUID eventId, String resourcePath, String body) {
        assertThat(mvc.perform(put("/api/organizer/events/{eventId}/" + resourcePath, eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.active", value -> assertThat(value).isEqualTo(false));
    }

    private String questionRequestBody(boolean active) {
        return objectMapper.writeValueAsString(Map.of(
                "questionText", "Dietary restrictions?",
                "questionType", "TEXT",
                "required", true,
                "sortOrder", 1,
                "active", active));
    }

    private String typeRequestBody(boolean active) {
        return objectMapper.writeValueAsString(Map.of(
                "name", "Student", "description", "Student attendee",
                "capacity", 10, "active", active, "sortOrder", 1));
    }

    private String createTypedQuestion(UUID eventId, String questionType, boolean active) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "questionText", "A " + questionType + " question?",
                "questionType", questionType,
                "required", false,
                "sortOrder", 1,
                "active", active));
        String response = assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-questions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }
}
