package io.github.priyanarora.qeue.registrationservice.registration;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** An attendee reads their own registration state for one event. */
class CallerRegistrationIntegrationTests extends RegistrationIntegrationTest {
    private static final String NOT_REGISTERED = """
            {"registrationId": null}
            """;

    @Test
    void callerRegistrationStateShowsOnlyOwnRegistration_CAP32() throws Exception {
        UUID eventId = publishedEvent();
        UUID registeredId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        UUID registrationId = registerAndReadId(eventId, registeredId, "owner@example.com", "owner-key");

        assertThat(callerRegistration(eventId, registeredId, "owner@example.com")).hasStatusOk().bodyJson()
                .isStrictlyEqualTo("""
                        {"registrationId": "%s"}
                        """.formatted(registrationId));
        assertThat(callerRegistration(eventId, otherId, "other@example.com")).hasStatusOk().bodyJson()
                .isStrictlyEqualTo(NOT_REGISTERED);
    }

    @Test
    void cancelledRegistrationLeavesCallerUnregistered_CAP32() throws Exception {
        UUID eventId = publishedEvent();
        UUID attendeeId = UUID.randomUUID();
        UUID registrationId = registerAndReadId(eventId, attendeeId, "cancelled@example.com", "cancelled-key");
        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", registrationId)
                .headers(attendeeHeaders(attendeeId, "cancelled@example.com")))).hasStatusOk();

        assertThat(callerRegistration(eventId, attendeeId, "cancelled@example.com")).hasStatusOk().bodyJson()
                .isStrictlyEqualTo(NOT_REGISTERED);
    }

    private UUID publishedEvent() {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        return eventId;
    }

    private MvcTestResult callerRegistration(UUID eventId, UUID attendeeId, String email) {
        return mvc.perform(get("/api/me/events/{eventId}/registration", eventId)
                .headers(attendeeHeaders(attendeeId, email)));
    }
}
