package io.github.priyanarora.qeue.registrationservice.inventory;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** The public seat counts, read with no signed-in user. */
class AvailabilityIntegrationTests extends RegistrationIntegrationTest {
    private static final String EVENT_NOT_FOUND = "Event not found";

    @Test
    void publicAvailabilityCarriesAvailableSeatsPerType_CAP32() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID smallTypeId = UUID.randomUUID();
        UUID largeTypeId = UUID.randomUUID();
        publish(eventId, 3, List.of(type(smallTypeId, "Small", 1), type(largeTypeId, "Large", 5)));
        assertThat(tryRegister(eventId, UUID.randomUUID(), "small@example.com", "small-key", smallTypeId)).isTrue();
        assertThat(tryRegister(eventId, UUID.randomUUID(), "large@example.com", "large-key", largeTypeId)).isTrue();

        assertThat(availability(eventId)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"availableSeats": 1, "registrationTypes": [
                  {"registrationTypeId": "%s", "availableSeats": 0},
                  {"registrationTypeId": "%s", "availableSeats": 1}
                ]}
                """.formatted(smallTypeId, largeTypeId));
    }

    @Test
    void everyTypeFullMeansEventSoldOut_CAP32() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        publish(eventId, 5, List.of(type(typeId, "Only", 1)));
        assertThat(tryRegister(eventId, UUID.randomUUID(), "only@example.com", "only-key", typeId)).isTrue();

        assertThat(availability(eventId)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"availableSeats": 0, "registrationTypes": [{"registrationTypeId": "%s", "availableSeats": 0}]}
                """.formatted(typeId));
    }

    @Test
    void eventWithoutTypesCountsItsOwnSeats_CAP32() throws Exception {
        UUID eventId = UUID.randomUUID();
        publish(eventId, 2, List.of());
        registerAndReadId(eventId, UUID.randomUUID(), "plain@example.com", "plain-key");

        assertThat(availability(eventId)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"availableSeats": 1, "registrationTypes": []}
                """);
    }

    @Test
    void cancelledOrUnknownEventHasNoAvailability_CAP32() throws Exception {
        UUID cancelledEventId = UUID.randomUUID();
        publish(cancelledEventId, 2, List.of());
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventCancelled", cancelledEventId, "Gone Lab", 2),
                null);

        assertThat(availability(UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND).bodyJson()
                .extractingPath("$.detail").isEqualTo(EVENT_NOT_FOUND);
        assertThat(availability(cancelledEventId)).hasStatus(HttpStatus.NOT_FOUND).bodyJson()
                .extractingPath("$.detail").isEqualTo(EVENT_NOT_FOUND);
    }

    private void publish(UUID eventId, int capacity, List<Map<String, Object>> types) throws Exception {
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Seats Lab", capacity,
                Map.of("registrationTypes", types)), null);
    }

    private static Map<String, Object> type(UUID typeId, String name, int capacity) {
        return Map.of("registrationTypeId", typeId, "name", name, "capacity", capacity);
    }

    private MvcTestResult availability(UUID eventId) {
        return mvc.perform(get("/api/events/{eventId}/availability", eventId));
    }
}
