package io.github.priyanarora.qeue.eventservice.outbox;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static io.github.priyanarora.qeue.eventservice.config.EventRabbitConfig.SURVEY_PUBLISHED_ROUTING_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class EventOutboxIntegrationTests extends EventIntegrationTest {
    @Test
    void eventPublishedCarriesActiveQuestionsAndAnnouncesDraftActiveSurveyAfterIt() throws Exception {
        UUID eventId = createDraftEvent("Published Setup " + UUID.randomUUID(), 20).id();
        String questionId = createQuestion(eventId, true);
        JsonNode survey = createSurvey(eventId);

        publish(eventId);

        EventOutboxMessage eventPublished = outboxMessage(eventId, "EventPublished").orElseThrow();
        assertThat(objectMapper.readTree(eventPublished.getPayloadJson()).get("registrationQuestions"))
                .isEqualTo(objectMapper.readTree("[{\"questionId\":\"" + questionId + "\",\"required\":true}]"));
        EventOutboxMessage surveyPublished = outboxMessage(eventId, "SurveyPublished").orElseThrow();
        assertThat(surveyPublished.getRoutingKey()).isEqualTo(SURVEY_PUBLISHED_ROUTING_KEY);
        JsonNode surveyPayload = objectMapper.readTree(surveyPublished.getPayloadJson());
        assertThat(surveyPayload.get("surveyId").asText()).isEqualTo(survey.get("id").asText());
        assertThat(surveyPayload.get("questions")).isEqualTo(objectMapper.readTree(
                "[{\"questionId\":\"" + survey.at("/questions/0/id").asText()
                        + "\",\"required\":true,\"questionType\":\"RATING_1_TO_5\"}]"));
        assertThat(surveyPublished.getSeq()).isGreaterThan(eventPublished.getSeq());
    }

    // registration-service parses these exact fields, so a rename here must fail a test, not a deployment
    @Test
    void eventMessagesCarryExactlyTheFieldsRegistrationServiceParses() throws Exception {
        UUID eventId = createDraftEvent("Message Shape " + UUID.randomUUID(), 20).id();
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-types", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody("registration-types", Instant.now()))))
                .hasStatus(HttpStatus.CREATED);
        createQuestion(eventId, true);
        publish(eventId);
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId).headers(organizerHeaders())))
                .hasStatusOk();

        for (String eventType : List.of("EventPublished", "EventCancelled")) {
            JsonNode payload = objectMapper.readTree(outboxMessage(eventId, eventType).orElseThrow().getPayloadJson());
            assertThat(payload.propertyNames()).containsExactlyInAnyOrder(
                    "eventType", "eventId", "organizerId", "title", "startsAt", "capacity", "venueName", "timezone",
                    "registrationTypes", "registrationQuestions");
            assertThat(payload.get("eventType").asText()).isEqualTo(eventType);
            assertThat(payload.get("capacity").isInt()).isTrue();
            assertThat(Instant.parse(payload.get("startsAt").asText())).isNotNull();
        }

        String publishedJson = outboxMessage(eventId, "EventPublished").orElseThrow().getPayloadJson();
        JsonNode published = objectMapper.readTree(publishedJson);
        assertThat(published.at("/registrationTypes/0").propertyNames())
                .containsExactlyInAnyOrder("registrationTypeId", "name", "capacity");
        assertThat(published.at("/registrationQuestions/0").propertyNames())
                .containsExactlyInAnyOrder("questionId", "required");
    }
}
