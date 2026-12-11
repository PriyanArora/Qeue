package io.github.priyanarora.qeue.registrationservice.web;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@ExtendWith(OutputCaptureExtension.class)
class SecurityLogIntegrationTests extends RegistrationIntegrationTest {
    private static final String OWNERSHIP_DENIED = "action=ownership_denied";

    @Test
    void ownershipDenialIsLogged_OBS3(CapturedOutput output) throws Exception {
        UUID organizerId = UUID.randomUUID();
        UUID otherOrganizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID otherAttendeeId = UUID.randomUUID();
        String otherEmail = "other-" + otherAttendeeId + "@example.com";
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Owned Lab", 5,
                Map.of("organizerId", organizerId)));
        UUID registrationId = registerAndReadId(eventId, ownerId, "owner-" + ownerId + "@example.com", "owned");

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", registrationId)
                .headers(attendeeHeaders(otherAttendeeId, otherEmail)))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.perform(get("/api/me/registrations/{registrationId}/ticket", registrationId)
                .headers(attendeeHeaders(otherAttendeeId, otherEmail)))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/registrations", eventId)
                .headers(organizerHeaders(otherOrganizerId)))).hasStatus(HttpStatus.NOT_FOUND);

        List<String> denials = output.getAll().lines().filter(line -> line.contains(OWNERSHIP_DENIED)).toList();
        assertThat(denials)
                .filteredOn(line -> line.contains("userId=" + otherAttendeeId)
                        && line.contains("registrationId=" + registrationId))
                .hasSize(2);
        assertThat(denials)
                .filteredOn(line -> line.contains("userId=" + otherOrganizerId) && line.contains("eventId=" + eventId))
                .hasSize(1);
        assertThat(denials).noneMatch(line -> line.contains(otherEmail));
    }

    @Test
    void missingRegistrationIsNotADenial_OBS3(CapturedOutput output) throws Exception {
        UUID missingId = UUID.randomUUID();

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", missingId)
                .headers(attendeeHeaders(UUID.randomUUID(), "nobody@example.com")))).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(output.getAll()).doesNotContain(OWNERSHIP_DENIED);
    }

    @Test
    void surveyWithoutRegistrationIsLogged_OBS3(CapturedOutput output) throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Survey Lab", 5));
        eventInventoryConsumer.consumeEventMessage(surveyMessage(eventId, surveyId,
                List.of(surveyQuestion(questionId, false, "TEXT"))));

        assertThat(mvc.perform(post("/api/events/{eventId}/surveys/{surveyId}/responses", eventId, surveyId)
                        .headers(attendeeHeaders(attendeeId, "unregistered@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("answers", List.of(Map.of(
                                "questionId", questionId, "answerText", "Useful")))))))
                .hasStatus(HttpStatus.FORBIDDEN);

        assertThat(output.getAll().lines())
                .anyMatch(line -> line.contains("action=forbidden") && line.contains("userId=" + attendeeId)
                        && line.contains("eventId=" + eventId));
    }
}
