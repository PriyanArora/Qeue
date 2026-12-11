package io.github.priyanarora.qeue.registrationservice.inventory;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;
import io.github.priyanarora.qeue.registrationservice.analytics.TypeCount;
import io.github.priyanarora.qeue.registrationservice.registration.Attendee;
import io.github.priyanarora.qeue.registrationservice.registration.CheckInStatus;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRequestDTO;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class InventoryProjectionIntegrationTests extends RegistrationIntegrationTest {
    // Each row pushes a count out of range on every row of the table, inside a transaction that never commits
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "event_inventory | -1",
            "event_inventory | capacity + 1",
            "registration_type_inventory | -1",
            "registration_type_inventory | capacity + 1"
    })
    void confirmedCountCheckRejectsDrift_CAP23(String table, String count) throws Exception {
        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", UUID.randomUUID(), "Drift Lab", 5,
                Map.of("registrationTypes", List.of(Map.of("registrationTypeId", UUID.randomUUID(), "name",
                        "General", "capacity", 5)))));

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbcTemplate.update("update " + table + " set confirmed_count = " + count);
        })).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void eventSnapshotWithoutVenueNameIsRejected_CAP26() throws Exception {
        ObjectNode message = (ObjectNode) objectMapper.readTree(eventMessage("EventPublished", UUID.randomUUID(),
                "No Venue Lab", 10));
        message.remove("venueName");

        assertThatThrownBy(() -> eventInventoryConsumer.consumeEventMessage(message.toString()))
                .isInstanceOf(ConstraintViolationException.class);
    }

    @Test
    void eventPublishedMessageUpsertsInventory() throws Exception {
        UUID eventId = UUID.randomUUID();

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Projected Java Day", 44));

        EventInventory inventory = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(inventory.getTitle()).isEqualTo("Projected Java Day");
        assertThat(inventory.getCapacity()).isEqualTo(44);
        assertThat(inventory.getConfirmedCount()).isEqualTo(0);
        assertThat(inventory.getEventStatus()).isEqualTo(EventStatus.PUBLISHED);
    }

    @Test
    void eventPublishedMessageProjectsEachRegistrationType() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID vipId = UUID.randomUUID();

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Typed Lab", 30,
                Map.of("registrationTypes", List.of(
                Map.of("registrationTypeId", studentId, "name", "Student", "capacity", 20),
                Map.of("registrationTypeId", vipId, "name", "VIP", "capacity", 5)))));

        assertThat(typeInventoryRepository.findAllById(List.of(studentId, vipId)))
                .extracting(RegistrationTypeInventory::getRegistrationTypeId, RegistrationTypeInventory::getEventId,
                        RegistrationTypeInventory::getName, RegistrationTypeInventory::getCapacity,
                        RegistrationTypeInventory::getConfirmedCount, RegistrationTypeInventory::isActive)
                .containsExactlyInAnyOrder(
                        tuple(studentId, eventId, "Student", 20, 0, true),
                        tuple(vipId, eventId, "VIP", 5, 0, true));
    }

    @Test
    void replayedMessagesKeepEachProjectedQuestionOnce() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID surveyId = UUID.randomUUID();
        UUID registrationQuestionId = UUID.randomUUID();
        UUID surveyQuestionId = UUID.randomUUID();
        String published = eventMessage("EventPublished", eventId, "Replay Lab", 10, Map.of("registrationQuestions",
                List.of(
                textQuestion(registrationQuestionId, true))));
        String survey = surveyMessage(eventId, surveyId, List.of(surveyQuestion(surveyQuestionId, true,
                "RATING_1_TO_5")));

        for (int delivery = 0; delivery < 2; delivery++) {
            eventInventoryConsumer.consumeEventMessage(published);
            eventInventoryConsumer.consumeEventMessage(survey);
        }

        assertThat(questionInventoryRepository.findByEventId(eventId))
                .extracting(RegistrationQuestionInventory::getQuestionId, RegistrationQuestionInventory::isRequired)
                .containsExactly(tuple(registrationQuestionId, true));
        assertThat(surveyQuestionInventoryRepository.findBySurveyId(surveyId))
                .extracting(SurveyQuestionInventory::getQuestionId, SurveyQuestionInventory::isRequired,
                        SurveyQuestionInventory::getQuestionType)
                .containsExactly(tuple(surveyQuestionId, true, QuestionType.RATING_1_TO_5));
    }

    // The same field list the EventPublished schema pins for event-service's producer test.
    @Test
    void messageRecordAcceptsExactlyTheFieldsEventServiceSends() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID questionId = UUID.randomUUID();
        String json = objectMapper.writeValueAsString(Map.ofEntries(
                Map.entry("eventType", "EventPublished"), Map.entry("eventId", eventId),
                Map.entry("organizerId", UUID.randomUUID()), Map.entry("title", "Shape"),
                Map.entry("startsAt", Instant.now().plusSeconds(60)),
                Map.entry("endsAt", Instant.now().plusSeconds(120)),
                Map.entry("capacity", 5), Map.entry("venueName", "Hall"), Map.entry("timezone", "UTC"),
                Map.entry("registrationTypes",
                        List.of(Map.of("registrationTypeId", typeId, "name", "General", "capacity", 5))),
                Map.entry("registrationQuestions", List.of(textQuestion(questionId, true)))));

        EventInventoryMessage message = objectMapper.readerFor(EventInventoryMessage.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .readValue(json);

        assertThat(message.registrationTypes())
                .extracting(EventInventoryMessage.RegistrationTypeProjection::registrationTypeId)
                .containsExactly(typeId);
        assertThat(message.registrationQuestions()).extracting(EventInventoryMessage.QuestionProjection::questionId)
                .containsExactly(questionId);
        assertThat(message).hasNoNullFieldsOrPropertiesExcept("surveyId", "questions");
    }

    @Test
    void duplicateEventPublishedMessageDoesNotResetConfirmedCount() throws Exception {
        UUID eventId = UUID.randomUUID();

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Projected Capacity Lab",
                10));
        registerAndReadId(eventId, UUID.randomUUID(), "kept-one@example.com", "kept-one");
        registerAndReadId(eventId, UUID.randomUUID(), "kept-two@example.com", "kept-two");

        eventInventoryConsumer.consumeEventMessage(eventMessage("EventPublished", eventId, "Projected Capacity Lab",
                10));

        EventInventory projectedAgain = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(projectedAgain.getConfirmedCount()).isEqualTo(2);
        assertThat(projectedAgain.getEventStatus()).isEqualTo(EventStatus.PUBLISHED);
    }

    @Test
    void eventCancelledMessageMarksInventoryCancelled() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 10, 0, EventStatus.PUBLISHED));
        EventInventory published = inventoryRepository.findById(eventId).orElseThrow();
        Instant startsAt = published.getStartsAt();
        Instant endsAt = published.getEndsAt();
        registerAndReadId(eventId, UUID.randomUUID(), "seat-one@example.com", "seat-one");
        registerAndReadId(eventId, UUID.randomUUID(), "seat-two@example.com", "seat-two");
        registerAndReadId(eventId, UUID.randomUUID(), "seat-three@example.com", "seat-three");

        eventInventoryConsumer.consumeEventMessage(cancelledMessage(eventId));

        EventInventory inventory = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(inventory.getConfirmedCount()).isEqualTo(0);
        assertThat(inventory.getEventStatus()).isEqualTo(EventStatus.CANCELLED);
        // The slim EventCancelled leaves the snapshot from EventPublished as it was
        assertThat(inventory)
                .extracting(EventInventory::getTitle, EventInventory::getVenueName, EventInventory::getTimezone,
                        EventInventory::getStartsAt, EventInventory::getEndsAt, EventInventory::getCapacity)
                .containsExactly("Inventory " + eventId, "Test Hall", "UTC", startsAt, endsAt, 10);
    }

    @Test
    void projectionWaitsForConcurrentRegistrationInsteadOfFailing() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        String message = eventMessage("EventPublished", eventId, "Busy Lab", 10);

        // The test transaction plays a registration that took a seat
        lockRaces().runWhileLocked(
                () -> {
                    lockEvent(eventId);
                    jdbcTemplate.update(
                            "update event_inventory set confirmed_count = 1 where event_id = ?",
                            eventId);
                },
                1,
                () -> {
                    eventInventoryConsumer.consumeEventMessage(message);
                    return null;
                }
        );

        EventInventory projected = inventoryRepository.findById(eventId).orElseThrow();
        assertThat(projected.getCapacity()).isEqualTo(10);
        assertThat(projected.getConfirmedCount()).isEqualTo(1);
    }

    @Test
    void eventPublishedAfterEventCancelledIsIgnored() throws Exception {
        UUID eventId = UUID.randomUUID();
        String published = eventMessage("EventPublished", eventId, "Late Publish Lab", 10);
        eventInventoryConsumer.consumeEventMessage(published);
        eventInventoryConsumer.consumeEventMessage(cancelledMessage(eventId));

        eventInventoryConsumer.consumeEventMessage(published);

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getEventStatus())
                .isEqualTo(EventStatus.CANCELLED);
    }

    // Each row drops one field from a full snapshot, so the message is rejected rather than defaulted
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''                       | timezone     | timezone: must not be blank",
            "''                       | endsAt       | endsAt: must not be null",
            "/registrationQuestions/0 | required     | registrationQuestions[0].required: must not be null",
            "/registrationQuestions/0 | questionType | registrationQuestions[0].questionType: must not be null"
    })
    void eventPublishedWithoutARequiredSnapshotFieldIsRejected_CAP16(String parent, String field,
            String violation) throws Exception {
        UUID eventId = UUID.randomUUID();
        ObjectNode message = (ObjectNode) objectMapper.readTree(eventMessage("EventPublished", eventId,
                "Malformed Lab", 10, Map.of("registrationQuestions", List.of(
                        Map.of("questionId", UUID.randomUUID(), "required", true, "questionType", "YES_NO")))));
        ((ObjectNode) message.at(parent)).remove(field);

        assertThatThrownBy(() -> eventInventoryConsumer.consumeEventMessage(message.toString()))
                .isInstanceOf(ConstraintViolationException.class)
                .hasMessageContaining(violation);
        assertThat(inventoryRepository.findById(eventId)).isEmpty();
    }

    @Test
    void surveyPublishedWithoutQuestionsIsRejected() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        String message = objectMapper.writeValueAsString(Map.of(
                "eventType", "SurveyPublished", "eventId", eventId, "surveyId", UUID.randomUUID()));

        assertThatThrownBy(() -> eventInventoryConsumer.consumeEventMessage(message))
                .isInstanceOf(ConstraintViolationException.class)
                .hasMessageContaining("questions: must not be null");
        assertThat(inventoryRepository.findById(eventId).orElseThrow().getActiveSurveyId()).isNull();
    }

    @Test
    void eventCancelledCancelsConfirmedRegistrationsOnceWithReason() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID leaverId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "General", 5));
        UUID first = registrationService.register(eventId,
                new Attendee(UUID.randomUUID(), "cascade-one@example.com", "Cascade One"),
                new RegistrationRequestDTO("cascade-one", typeId, List.of())).registrationId();
        UUID second = registrationService.register(eventId,
                new Attendee(UUID.randomUUID(), "cascade-two@example.com", "Cascade Two"),
                new RegistrationRequestDTO("cascade-two", typeId, List.of())).registrationId();
        UUID leaver = registrationService.register(eventId,
                new Attendee(leaverId, "cascade-leaver@example.com", "Cascade Leaver"),
                new RegistrationRequestDTO("cascade-leaver", typeId, List.of())).registrationId();
        registrationService.cancel(leaver, leaverId);
        assertThat(analyticsRepository.countConfirmedByType(eventId))
                .containsExactly(new TypeCount("General", 2));
        String cancelled = cancelledMessage(eventId);

        eventInventoryConsumer.consumeEventMessage(cancelled);
        eventInventoryConsumer.consumeEventMessage(cancelled);

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
        assertThat(typeInventoryRepository.findById(typeId).orElseThrow().getConfirmedCount()).isZero();

        for (UUID registrationId : List.of(first, second)) {
            Registration registration = registrationRepository.findById(registrationId).orElseThrow();
            assertThat(registration.getStatus()).isEqualTo(RegistrationStatus.CANCELLED);
            assertThat(registration.getCancelledAt()).isNotNull();
            assertThat(outboxRows(registrationId, "RegistrationCancelled")).isEqualTo(1);
            String payload = outboxMessage(registrationId, "RegistrationCancelled").orElseThrow().getPayloadJson();
            assertThat(objectMapper.readTree(payload).get("reason").asText()).isEqualTo("EVENT_CANCELLED");
        }

        String leaverPayload = outboxMessage(leaver, "RegistrationCancelled").orElseThrow().getPayloadJson();
        assertThat(objectMapper.readTree(leaverPayload).get("reason").asText()).isEqualTo("ATTENDEE");
    }

    @Test
    void eventCancelCancelsCheckedInRegistrations_CXL13() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID attendeeId = UUID.randomUUID();
        String email = "cascade-in@example.com";
        inventoryRepository.saveAndFlush(inventory(eventId, organizerId, 5, 0, EventStatus.PUBLISHED));
        typeInventoryRepository.saveAndFlush(typeInventory(eventId, typeId, "General", 5));
        UUID checkedIn = registrationService.register(eventId, new Attendee(attendeeId, email, email),
                new RegistrationRequestDTO("cascade-in", typeId, List.of())).registrationId();
        UUID notCheckedIn = registrationService.register(eventId,
                new Attendee(UUID.randomUUID(), "cascade-out@example.com", "Cascade Out"),
                new RegistrationRequestDTO("cascade-out", typeId, List.of())).registrationId();
        assertThat(checkIn(organizerId, eventId, readTicketCode(checkedIn, attendeeId, email))).hasStatusOk();

        eventInventoryConsumer.consumeEventMessage(cancelledMessage(eventId));

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
        assertThat(typeInventoryRepository.findById(typeId).orElseThrow().getConfirmedCount()).isZero();
        assertThat(registrationRepository.findAllById(List.of(checkedIn, notCheckedIn)))
                .extracting(Registration::getStatus, Registration::getCheckInStatus)
                .containsExactlyInAnyOrder(tuple(RegistrationStatus.CANCELLED, CheckInStatus.CHECKED_IN),
                        tuple(RegistrationStatus.CANCELLED, CheckInStatus.NOT_CHECKED_IN));

        for (UUID registrationId : List.of(checkedIn, notCheckedIn)) {
            assertThat(outboxRows(registrationId, "RegistrationCancelled")).isEqualTo(1);
            String payload = outboxMessage(registrationId, "RegistrationCancelled").orElseThrow().getPayloadJson();
            assertThat(objectMapper.readTree(payload).get("reason").asText()).isEqualTo("EVENT_CANCELLED");
        }

        // An already cancelled registration answers 200 before the check-in rule is asked
        assertThat(cancelAsAttendee(checkedIn, attendeeId, email))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));
        assertThat(outboxRows(checkedIn, "RegistrationCancelled")).isEqualTo(1);
    }

    @Test
    void lateEventCancelledStillCancelsAfterTheEnd_CXL14() throws Exception {
        UUID eventId = UUID.randomUUID();
        inventoryRepository.saveAndFlush(inventory(eventId, UUID.randomUUID(), 5, 0, EventStatus.PUBLISHED));
        UUID first = registerAndReadId(eventId, UUID.randomUUID(), "late-one@example.com", "late-one");
        UUID second = registerAndReadId(eventId, UUID.randomUUID(), "late-two@example.com", "late-two");
        endEvent(eventId);

        eventInventoryConsumer.consumeEventMessage(cancelledMessage(eventId));

        assertThat(inventoryRepository.findById(eventId).orElseThrow().getConfirmedCount()).isZero();
        assertThat(registrationRepository.findAllById(List.of(first, second)))
                .extracting(Registration::getStatus)
                .containsOnly(RegistrationStatus.CANCELLED);

        for (UUID registrationId : List.of(first, second)) {
            String payload = outboxMessage(registrationId, "RegistrationCancelled").orElseThrow().getPayloadJson();
            assertThat(objectMapper.readTree(payload).get("reason").asText()).isEqualTo("EVENT_CANCELLED");
        }
    }
}
