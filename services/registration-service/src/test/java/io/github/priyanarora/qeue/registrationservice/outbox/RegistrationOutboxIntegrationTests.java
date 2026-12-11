package io.github.priyanarora.qeue.registrationservice.outbox;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Each message kind registration-service sends, checked against its AsyncAPI schema. */
class RegistrationOutboxIntegrationTests extends RegistrationIntegrationTest {
    private static final String ZONE = "America/Halifax";
    private static final String EMAIL = "contract@example.com";

    /** One way to cancel a registration, named by the reason it gives. */
    @FunctionalInterface
    private interface Cancellation {
        void cancel(Registered registered) throws Exception;
    }

    private record Registered(UUID eventId, UUID organizerId, UUID attendeeId, UUID registrationId) {
    }

    private final Map<String, Cancellation> cancellations = Map.of(
            "ATTENDEE", registered -> assertThat(mvc.perform(post("/api/registrations/{registrationId}/cancel",
                            registered.registrationId())
                            .headers(attendeeHeaders(registered.attendeeId(), EMAIL))))
                    .hasStatusOk(),
            "EVENT_CANCELLED", registered -> eventInventoryConsumer.consumeEventMessage(
                    cancelledMessage(registered.eventId()), null));

    @Test
    void registrationConfirmedPayloadMatchesAsyncApi_OUT16() throws Exception {
        Registered registered = registerInZone();

        assertPayload(registered, "RegistrationConfirmed");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ATTENDEE", "EVENT_CANCELLED"})
    void registrationCancelledPayloadMatchesAsyncApi_OUT16(String reason) throws Exception {
        Registered registered = registerInZone();

        Optional.ofNullable(cancellations.get(reason))
                .orElseThrow(() -> new IllegalArgumentException("No cancellation for " + reason))
                .cancel(registered);

        String payload = assertPayload(registered, "RegistrationCancelled");
        assertThat(objectMapper.readTree(payload).get("reason").asText()).isEqualTo(reason);
    }

    @Test
    void checkInCompletedPayloadMatchesAsyncApi_OUT16() throws Exception {
        Registered registered = registerInZone();
        String ticketCode = readTicketCode(registered.registrationId(), registered.attendeeId(), EMAIL);

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/check-in", registered.eventId())
                        .headers(organizerHeaders(registered.organizerId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ticketCode", ticketCode)))))
                .hasStatusOk();

        assertPayload(registered, "CheckInCompleted");
    }

    private Registered registerInZone() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Contract Lab", 5,
                Map.of("organizerId", organizerId, "timezone", ZONE)), null);
        UUID registrationId = registerAndReadId(eventId, attendeeId, EMAIL, "contract-" + eventId);
        return new Registered(eventId, organizerId, attendeeId, registrationId);
    }

    // Every payload also carries the event's zone, so emails can show local time
    private String assertPayload(Registered registered, String messageName) throws Exception {
        String payload = outboxMessage(registered.registrationId(), messageName).orElseThrow().getPayloadJson();
        AsyncApiContract.assertPayloadMatches(messageName, payload);
        assertThat(objectMapper.readTree(payload).get("timezone").asText()).isEqualTo(ZONE);
        return payload;
    }
}
