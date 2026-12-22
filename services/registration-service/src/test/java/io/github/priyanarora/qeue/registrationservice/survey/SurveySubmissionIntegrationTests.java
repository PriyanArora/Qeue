package io.github.priyanarora.qeue.registrationservice.survey;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class SurveySubmissionIntegrationTests extends RegistrationIntegrationTest {
    private static final String INSERT_SUBMISSION = "insert into survey_submissions "
            + "(id, survey_id, event_id, attendee_id, submitted_at) values (?, ?, ?, ?, now())";

    // The test transaction holds an uncommitted submission, so the request passes the exists check and hits the key
    @Test
    void duplicateSurveySubmissionSaysAlreadySubmitted_CAP12() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId, List.of(surveyQuestion(questionId,
                false, "TEXT"))));
        registerAndReadId(eventId, attendeeId, "survey-race@example.com", "survey-race");
        String requestBody = objectMapper.writeValueAsString(Map.of("answers", List.of(Map.of(
                "questionId", questionId, "answerText", "Useful"))));

        List<MvcTestResult> results = lockRaces().runWhileLocked(
                () -> jdbcTemplate.update(INSERT_SUBMISSION, UUID.randomUUID(), surveyId, eventId, attendeeId),
                1,
                () -> mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "survey-race@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)));

        assertThat(results.getFirst())
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Survey already submitted");
    }

    @Test
    void blankSurveyTextIsStoredAsNull_CAP12() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID ratingId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId, List.of(surveyQuestion(ratingId,
                true, "RATING_1_TO_5"))));
        registerAndReadId(eventId, attendeeId, "survey-blank@example.com", "survey-blank");

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "survey-blank@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", List.of(Map.of(
                                "questionId", ratingId, "answerText", " ", "ratingValue", 4)))))))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.answers[0].answerText", value -> assertThat(value).isNull())
                .hasPathSatisfying("$.answers[0].ratingValue", value -> assertThat(value).isEqualTo(4));
    }

    @Test
    void surveySubmissionRequiresConfirmedRegistrationAndRejectsDuplicateSubmission() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId, List.of(surveyQuestion(questionId,
                false, "TEXT"))));
        registerAndReadId(eventId, attendeeId, "survey@example.com", "survey-registration");

        String requestBody = objectMapper.writeValueAsString(Map.of("answers", List.of(Map.of(
                "questionId", questionId,
                "answerText", "Useful"
        ))));
        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.answers[0].answerText", value -> assertThat(value).isEqualTo("Useful"));

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Survey already submitted"));

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(UUID.randomUUID(), "not-registered@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)))
                .hasStatus(HttpStatus.FORBIDDEN)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Only confirmed attendees can submit this survey"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content[0].surveyId", value -> assertThat(value).isEqualTo(surveyId.toString()));
    }

    @Test
    void surveyAnswersMustBeTheSurveysQuestionsCoverRequiredOnesAndMatchTheirType() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID ratingId = UUID.randomUUID();
        UUID commentId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, attendeeId, "survey-answers@example.com", "survey-answers");
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId, List.of(
                surveyQuestion(ratingId, true, "RATING_1_TO_5"), surveyQuestion(commentId, false, "TEXT"))));

        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(Map.of("questionId", commentId,
                "answerText", "Great"))),
                "Every required question needs an answer");
        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(
                Map.of("questionId", ratingId, "ratingValue", 5),
                Map.of("questionId", UUID.randomUUID(), "answerText", "x"))),
                        "Question does not belong to this survey");
        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(
                Map.of("questionId", ratingId, "ratingValue", 5),
                Map.of("questionId", ratingId, "ratingValue", 4))), "Each question can be answered only once");
        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(Map.of("questionId", ratingId,
                "answerText", "5"))),
                "Answer does not match the question type");
        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, List.of(
                Map.of("questionId", ratingId, "ratingValue", 5),
                Map.of("questionId", commentId, "ratingValue", 4))), "Answer does not match the question type");
        assertThat(submitSurvey(eventId, surveyId, attendeeId, List.of(
                Map.of("questionId", ratingId, "ratingValue", 5),
                Map.of("questionId", commentId, "answerText", "Great")))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void surveyIdMustBeTheLatestSurveyPublished() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID firstSurveyId = UUID.randomUUID();
        UUID secondSurveyId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, attendeeId, "active-survey@example.com", "active-survey");
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, firstSurveyId, List.of()));
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, secondSurveyId, List.of()));
        String body = objectMapper.writeValueAsString(Map.of("answers", List.of()));

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, UUID.randomUUID())
                        .headers(attendeeHeaders(attendeeId, "active-survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Survey not found"));
        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, firstSurveyId)
                        .headers(attendeeHeaders(attendeeId, "active-survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, secondSurveyId)
                        .headers(attendeeHeaders(attendeeId, "active-survey@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)))
                .hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @CsvSource({"maybe, 400", "yes, 400", "YES, 201", "NO, 201"})
    void yesNoAnswerRejectsFreeText_CAP12(String answerText, int expectedStatus) throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, attendeeId, "survey-answers@example.com", "survey-yes-no");
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId, List.of(
                surveyQuestion(questionId, true, "YES_NO"))));

        assertThat(submitSurvey(eventId, surveyId, attendeeId, List.of(Map.of("questionId", questionId,
                "answerText", answerText))))
                .hasStatus(expectedStatus);
    }

    @Test
    void answersOverTheTotalLengthAreRejected_CAP12() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        List<UUID> questionIds = Stream.generate(UUID::randomUUID).limit(6).toList();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, attendeeId, "survey-answers@example.com", "survey-long");
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId,
                questionIds.stream().map(id -> surveyQuestion(id, false, "TEXT")).toList()));
        List<Map<String, Object>> answers = questionIds.stream()
                .map(id -> Map.<String, Object>of("questionId", id, "answerText", "a".repeat(4000)))
                .toList();

        assertBadRequest(submitSurvey(eventId, surveyId, attendeeId, answers),
                "Answers cannot exceed 20000 characters in total");
        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.page.totalElements").isEqualTo(0);
        assertThat(submitSurvey(eventId, surveyId, attendeeId, answers.subList(0, 5))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void unknownSurveyIsNotFound_CAP12() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/surveys/{surveyId}/responses", eventId,
                        UUID.randomUUID())
                        .headers(organizerHeaders(organizerId))))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Survey not found"));
    }

    private MvcTestResult submitSurvey(
            UUID eventId,
            UUID surveyId,
            UUID attendeeId,
            List<Map<String, Object>> answers) {
        return mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                .headers(attendeeHeaders(attendeeId, "survey-answers@example.com"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("answers", answers))));
    }
}
