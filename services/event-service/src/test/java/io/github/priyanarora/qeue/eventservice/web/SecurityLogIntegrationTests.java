package io.github.priyanarora.qeue.eventservice.web;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@ExtendWith(OutputCaptureExtension.class)
class SecurityLogIntegrationTests extends EventIntegrationTest {
    private static final String OWNERSHIP_DENIED = "action=ownership_denied";

    @Test
    void missingUserHeadersAreLogged_OBS3(CapturedOutput output) {
        assertThat(mvc.perform(get("/api/organizer/events"))).hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(output.getAll()).contains("action=unauthorized reason=missing_user_headers");
    }

    @Test
    void wrongRoleAtServiceIsLogged_OBS3(CapturedOutput output) {
        UUID attendeeId = UUID.randomUUID();
        HttpHeaders attendee = organizerHeaders(attendeeId);
        attendee.set("X-User-Role", "ATTENDEE");

        assertThat(mvc.perform(get("/api/organizer/events").headers(attendee))).hasStatus(HttpStatus.FORBIDDEN);

        assertThat(output.getAll().lines())
                .anyMatch(line -> line.contains("action=forbidden userId=" + attendeeId)
                        && line.contains("required=ORGANIZER"))
                .noneMatch(line -> line.contains(attendeeId + "@example.com"));
    }

    @Test
    void ownershipDenialIsLogged_OBS3(CapturedOutput output) throws Exception {
        UUID eventId = createDraftEvent("Owned " + UUID.randomUUID(), 20).id();
        UUID otherOrganizerId = UUID.randomUUID();

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}", eventId)
                .headers(organizerHeaders(otherOrganizerId)))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.perform(get("/api/organizer/events/{eventId}", UUID.randomUUID())
                .headers(organizerHeaders(otherOrganizerId)))).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(output.getAll().lines().filter(line -> line.contains(OWNERSHIP_DENIED)))
                .singleElement()
                .satisfies(line -> assertThat(line)
                        .contains("userId=" + otherOrganizerId)
                        .contains("eventId=" + eventId));
    }

    @Test
    void publishAndCancelAreLoggedWithOrganizerId_OBS3(CapturedOutput output) throws Exception {
        UUID eventId = createDraftEvent("Logged " + UUID.randomUUID(), 20).id();

        publish(eventId);
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                .headers(organizerHeaders()))).hasStatusOk();

        String lifecycle = "userId=" + ORGANIZER_ID + " eventId=" + eventId;
        assertThat(output.getAll())
                .contains("action=event_published " + lifecycle)
                .contains("action=event_cancelled " + lifecycle);
    }
}
