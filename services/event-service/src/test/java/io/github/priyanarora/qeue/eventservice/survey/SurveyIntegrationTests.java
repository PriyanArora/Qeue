package io.github.priyanarora.qeue.eventservice.survey;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutboxMessage;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class SurveyIntegrationTests extends EventIntegrationTest {
    @Test
    void activeSurveyCreatedAfterPublishWritesSurveyPublished() throws Exception {
        UUID eventId = createDraftEvent("Late Survey " + UUID.randomUUID(), 20).id();
        publish(eventId);
        assertThat(outboxMessage(eventId, "SurveyPublished")).isEmpty();

        String surveyId = createSurvey(eventId).get("id").asText();

        EventOutboxMessage row = outboxMessage(eventId, "SurveyPublished").orElseThrow();
        assertThat(objectMapper.readTree(row.getPayloadJson()).get("eventId").asText()).isEqualTo(eventId.toString());
        assertThat(objectMapper.readTree(row.getPayloadJson()).get("surveyId").asText()).isEqualTo(surveyId);
        assertThat(objectMapper.readTree(row.getPayloadJson()).at("/questions/0/questionType").asText()).isEqualTo("RATING_1_TO_5");
    }
}
