package io.github.priyanarora.qeue.registrationservice.analytics;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.inventory.EventStatus;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class AnalyticsIntegrationTests extends RegistrationIntegrationTest {
    @Test
    void analyticsCountsConfirmedCancelledCheckInsAndNoShows() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID firstAttendeeId = UUID.randomUUID();
        UUID secondAttendeeId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 3, 0, EventStatus.PUBLISHED));

        UUID firstRegistrationId = registerAndReadId(eventId, firstAttendeeId, "analytics-one@example.com",
                "analytics-one");
        UUID secondRegistrationId = registerAndReadId(eventId, secondAttendeeId, "analytics-two@example.com",
                "analytics-two");

        String ticketResponse = assertThat(mvc.perform(get("/api/me/registrations/{registrationId}/ticket",
                firstRegistrationId)
                        .headers(attendeeHeaders(firstAttendeeId, "analytics-one@example.com"))))
                .hasStatusOk()
                .actual().getResponse().getContentAsString();
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode",
                                objectMapper.readTree(ticketResponse).get("ticketCode").asText())))))
                .hasStatusOk();

        assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel", secondRegistrationId)
                        .headers(attendeeHeaders(secondAttendeeId, "analytics-two@example.com"))))
                .hasStatusOk();

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/analytics", eventId)
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.capacity", value -> assertThat(value).isEqualTo(3))
                .hasPathSatisfying("$.confirmedRegistrations", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$.cancelledRegistrations", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$.availableSeats", value -> assertThat(value).isEqualTo(2))
                .hasPathSatisfying("$.checkIns", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$.noShows", value -> assertThat(value).isEqualTo(0));
    }

    @Test
    void noShowsCountOnlyConfirmedRegistrations_CAP24() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID leaverId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 3, 0, EventStatus.PUBLISHED));
        registerAndReadId(eventId, UUID.randomUUID(), "absent@example.com", "absent");
        UUID leaverRegistrationId = registerAndReadId(eventId, leaverId, "leaver@example.com", "leaver");
        String ticketCode = readTicketCode(leaverRegistrationId, leaverId, "leaver@example.com");
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/check-in", eventId)
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", ticketCode)))))
                .hasStatusOk();
        // Only an event cancellation leaves a checked-in registration cancelled
        Registration leaver = registrationRepository.findById(leaverRegistrationId).orElseThrow();
        leaver.cancelWithEvent(Instant.now());
        registrationRepository.saveAndFlush(leaver);

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/analytics", eventId)
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.confirmedRegistrations", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$.checkIns", value -> assertThat(value).isEqualTo(0))
                .hasPathSatisfying("$.noShows", value -> assertThat(value).isEqualTo(1));
    }
}
