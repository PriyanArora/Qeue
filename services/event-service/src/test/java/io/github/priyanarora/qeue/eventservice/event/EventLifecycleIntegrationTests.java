package io.github.priyanarora.qeue.eventservice.event;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;
import io.github.priyanarora.qeue.eventservice.outbox.OutboxStatus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class EventLifecycleIntegrationTests extends EventIntegrationTest {
    // Each row breaks one constraint, on every row of the table, inside a transaction that never commits
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "events | capacity = 0",
            "events | ends_at = starts_at",
            "events | status = 'ARCHIVED'",
            "events | event_format = 'PHONE'",
            "registration_types | capacity = 0",
            "registration_types | sort_order = -1",
            "registration_questions | question_type = 'ESSAY'",
            "registration_questions | sort_order = -1",
            "sessions | ends_at = starts_at",
            "sessions | capacity = 0",
            "sessions | status = 'LIVE'",
            "survey_questions | question_type = 'ESSAY'",
            "event_outbox_messages | status = 'LOST'"
    })
    void databaseRejectsInvalidEventRow_EVT8(String table, String change) throws Exception {
        DraftEvent event = createDraftEvent("Constraint Rows " + UUID.randomUUID(), 20);
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/registration-types", event.id())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody("registration-types", event.startsAt()))))
                .hasStatus(HttpStatus.CREATED);
        createQuestion(event.id(), false);
        createSession(event.id(), event.startsAt(), createSpeaker(event.id(), "Constraint Speaker"));
        createSurvey(event.id());
        publish(event.id());

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbcTemplate.update("update " + table + " set " + change);
        })).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void createsValidDraftEvent() throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Valid Draft Event", 50))))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo("Valid Draft Event"))
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("DRAFT"))
                .doesNotHavePath("$.organizerId");
    }

    @Test
    void listOrganizerEventsShowsOnlyOwnEvents_ERR8() throws Exception {
        UUID organizerId = UUID.randomUUID();
        createDraftEvent("Someone Else's Event " + UUID.randomUUID(), 20);
        assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders(organizerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Own Event", 30))))
                .hasStatus(HttpStatus.CREATED);

        assertThat(mvc.perform(get("/api/organizer/events")
                        .headers(organizerHeaders(organizerId))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content.length()", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$.content[0].title", value -> assertThat(value).isEqualTo("Own Event"))
                .hasPathSatisfying("$.content[0].status", value -> assertThat(value).isEqualTo("DRAFT"));
    }

    @Test
    void publicEventResponsesHaveNoOrganizerId_AUTH20() throws Exception {
        UUID eventId = createDraftEvent("No Organizer Id " + UUID.randomUUID(), 20).id();
        publish(eventId);

        assertThat(mvc.perform(get("/api/events")))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.content[*].id", value -> assertThat(value).isNotEmpty())
                .hasPathSatisfying("$.content[*].organizerId", value -> assertThat(value).asArray().isEmpty());

        assertThat(mvc.perform(get("/api/events/{eventId}", eventId)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.id", value -> assertThat(value).isEqualTo(eventId.toString()))
                .doesNotHavePath("$.organizerId");
    }

    @Test
    void rejectsBlankTitle() throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("", 50))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Validation failed"))
                .hasPathSatisfying("$.fields.title", value -> assertThat(value).isEqualTo("Title is required"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\r", "\n", "\t", "\u0000", "\u0085"})
    void eventTitleRejectsControlCharacters_EVT1(String controlCharacter) throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Line" + controlCharacter + "break", 10))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.fields.title",
                        value -> assertThat(value).isEqualTo("Must be a single line without control characters"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"+02:00", "UTC+2", "GMT+2", "europe/london"})
    void rejectsFixedOffsetTimezone_EVT2(String timezone) throws Exception {
        Map<String, Object> body = new HashMap<>(objectMapper.readValue(eventRequest("Offset Event", 10), Map.class));
        body.put("timezone", timezone);

        assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.fields.timezone",
                        value -> assertThat(value).isEqualTo("Timezone must be an IANA time zone id"));
    }

    @Test
    void rejectsCapacityLessThanOne() throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Tiny Event", 0))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.capacity",
                        value -> assertThat(value).isEqualTo("Capacity must be at least 1"));
    }

    @ParameterizedTest
    @ValueSource(longs = {-86400, 0})
    void endBeforeStartIsReportedUnderEndsAt_ERR11(long endOffsetSeconds) throws Exception {
        Instant startsAt = Instant.now().plusSeconds(172800);
        Instant endsAt = startsAt.plusSeconds(endOffsetSeconds);

        assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.ofEntries(
                                Map.entry("title", "Invalid Time Event"),
                                Map.entry("description", "This event has an invalid time range."),
                                Map.entry("eventFormat", "IN_PERSON"),
                                Map.entry("category", "Testing"),
                                Map.entry("bannerImageUrl", ""),
                                Map.entry("venueName", "Test Hall"),
                                Map.entry("venueCity", "Springfield"),
                                Map.entry("venueAddress", "1 Test Way"),
                                Map.entry("timezone", "UTC"),
                                Map.entry("startsAt", startsAt),
                                Map.entry("endsAt", endsAt),
                                Map.entry("capacity", 10)
                        )))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.endsAt",
                        value -> assertThat(value).isEqualTo("End time must be after start time"));
    }

    @Test
    void organizerCanReadOwnDraftEvent() throws Exception {
        String title = "Organizer Draft Detail " + UUID.randomUUID();
        String response = assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(title, 30))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();
        String eventId = objectMapper.readTree(response).get("id").asText();

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo(title))
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("DRAFT"));
    }

    @Test
    void publishesListsCancelsAndWritesOutboxMessages() throws Exception {
        String title = "Publish Flow " + UUID.randomUUID();
        String response = assertThat(mvc.perform(post("/api/organizer/events")
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(title, 30))))
                .hasStatus(HttpStatus.CREATED)
                .actual().getResponse().getContentAsString();

        String eventId = objectMapper.readTree(response).get("id").asText();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("PUBLISHED"));

        assertThat(publicEventTitles()).contains(title);

        assertThat(outboxMessage(UUID.fromString(eventId), "EventPublished")
                .orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));

        assertThat(publicEventTitles()).doesNotContain(title);

        assertThat(outboxMessage(UUID.fromString(eventId), "EventCancelled")
                .orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);
    }

    @Test
    void cancellingDraftWritesNoOutboxRow() throws Exception {
        UUID eventId = createDraftEvent("Draft Cancel " + UUID.randomUUID(), 30).id();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));

        assertThat(outboxMessage(eventId, "EventCancelled")).isEmpty();
    }

    @Test
    void repeatCancelOfCancelledEventChangesNothing_CXL1() throws Exception {
        UUID eventId = createDraftEvent("Cancel Twice " + UUID.randomUUID(), 30).id();
        publish(eventId);
        String first = assertThat(cancel(eventId)).hasStatusOk().actual().getResponse().getContentAsString();
        String firstUpdatedAt = objectMapper.readTree(first).get("updatedAt").asText();

        assertThat(cancel(eventId))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"))
                .hasPathSatisfying("$.updatedAt", value -> assertThat(value).isEqualTo(firstUpdatedAt));
        assertThat(outboxRepository.findAll()).filteredOn(row -> row.getAggregateId().equals(eventId)
                && row.getEventType().equals("EventCancelled")).hasSize(1);
    }

    @Test
    void cancelledEventIsNotFoundOnPublicRead_CXL5() throws Exception {
        UUID eventId = createDraftEvent("Cancelled Read " + UUID.randomUUID(), 30).id();
        publish(eventId);
        assertThat(cancel(eventId)).hasStatusOk();

        assertThat(mvc.perform(get("/api/events/{eventId}", eventId)))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Published event not found with id " + eventId));
    }

    @Test
    void endedEventCannotBeCancelled_CXL14() throws Exception {
        UUID published = createDraftEvent("Ended Published " + UUID.randomUUID(), 30).id();
        publish(published);
        UUID draft = createDraftEvent("Ended Draft " + UUID.randomUUID(), 30).id();
        UUID cancelledEarly = createDraftEvent("Ended Cancelled " + UUID.randomUUID(), 30).id();
        publish(cancelledEarly);
        assertThat(cancel(cancelledEarly)).hasStatusOk();
        Instant ended = Instant.now().minus(1, ChronoUnit.HOURS);

        for (UUID eventId : List.of(published, draft, cancelledEarly)) {
            moveEventTimes(eventId, ended.minus(2, ChronoUnit.HOURS), ended);
        }

        for (UUID eventId : List.of(published, draft)) {
            assertThat(cancel(eventId))
                    .hasStatus(HttpStatus.CONFLICT)
                    .bodyJson()
                    .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Event has ended"));
            assertThat(outboxMessage(eventId, "EventCancelled")).isEmpty();
        }

        assertThat(eventRepository.findById(published).orElseThrow().getStatus()).isEqualTo(EventStatus.PUBLISHED);
        assertThat(eventRepository.findById(draft).orElseThrow().getStatus()).isEqualTo(EventStatus.DRAFT);
        assertThat(cancel(cancelledEarly))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("CANCELLED"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "GET,    '',                           ''",
            "GET,    /registration-questions,      ''",
            "GET,    /registration-types,          ''",
            "GET,    /speakers,                    ''",
            "GET,    /sessions,                    ''",
            "GET,    /surveys,                     ''",
            "PUT,    '',                           ''",
            "POST,   /publish,                     publish",
            "POST,   /cancel,                      cancel",
            "POST,   /registration-questions,      registration-questions",
            "PUT,    /registration-questions/{id}, registration-questions",
            "POST,   /registration-types,          registration-types",
            "PUT,    /registration-types/{id},     registration-types",
            "POST,   /speakers,                    speakers",
            "PUT,    /speakers/{id},               speakers",
            "DELETE, /speakers/{id},               speakers",
            "POST,   /sessions,                    sessions",
            "PUT,    /sessions/{id},               sessions",
            "DELETE, /sessions/{id},               sessions",
            "POST,   /surveys,                     surveys"
    })
    void otherOrganizersEventIsNotFound_EVT7(HttpMethod method, String subPath, String resource) throws Exception {
        String title = "Owned " + UUID.randomUUID();
        DraftEvent created = createDraftEvent(title, 20);
        UUID eventId = created.id();

        assertThat(mvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId, UUID.randomUUID())
                        .headers(organizerHeaders(UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody(resource, created.startsAt()))))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Event not found with id " + eventId));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders())))
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo(title))
                .hasPathSatisfying("$.status", value -> assertThat(value).isEqualTo("DRAFT"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "PUT,    '',                           ''",
            "POST,   /publish,                     publish",
            "POST,   /registration-questions,      registration-questions",
            "PUT,    /registration-questions/{id}, registration-questions",
            "POST,   /registration-types,          registration-types",
            "PUT,    /registration-types/{id},     registration-types"
    })
    void draftOnlyWritesShareOneConflictText_EVT3(HttpMethod method, String subPath, String resource)
            throws Exception {
        DraftEvent created = createDraftEvent("Published " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        publish(eventId);

        assertThat(mvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId, UUID.randomUUID())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody(resource, created.startsAt()))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Only draft events can be changed"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"publish", "cancel"})
    void eventCannotBeUpdatedOnceItLeavesDraft(String action) throws Exception {
        String title = "Left Draft " + UUID.randomUUID();
        UUID eventId = createDraftEvent(title, 20).id();
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/" + action, eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk();

        assertThat(mvc.perform(put("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Changed After " + action, 25))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Only draft events can be changed"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders())))
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo(title))
                .hasPathSatisfying("$.capacity", value -> assertThat(value).isEqualTo(20));
    }

    @ParameterizedTest
    @CsvSource({"publish, 1", "cancel, 0"})
    void eventCanOnlyBePublishedFromDraft(String action, int publishedRows) throws Exception {
        UUID eventId = createDraftEvent("Republish " + UUID.randomUUID(), 20).id();
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/" + action, eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk();
        EventStatus statusAfterAction = eventRepository.findById(eventId).orElseThrow().getStatus();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders())))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Only draft events can be changed"));

        assertThat(eventRepository.findById(eventId).orElseThrow().getStatus()).isEqualTo(statusAfterAction);
        assertThat(outboxRepository.findAll()).filteredOn(row -> row.getAggregateId().equals(eventId)
                && row.getEventType().equals("EventPublished")).hasSize(publishedRows);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "/registration-questions", "/registration-types", "/speakers", "/sessions", "/surveys/active"})
    void draftEventIsHiddenFromPublicReads(String subPath) throws Exception {
        UUID eventId = createDraftEvent("Hidden Draft " + UUID.randomUUID(), 20).id();

        assertThat(mvc.perform(get("/api/events/{eventId}" + subPath, eventId)))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Published event not found with id " + eventId));
    }

    @Test
    void missingEventLooksLikeADraftOnPublicRead_ERR3() throws Exception {
        UUID eventId = UUID.randomUUID();

        assertThat(mvc.perform(get("/api/events/{eventId}", eventId)))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Published event not found with id " + eventId);
    }

    @Test
    void updatingDraftSavesChangesAndRefreshesUpdatedAt() throws Exception {
        DraftEvent created = createDraftEvent("Before Update " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        String createdUpdatedAt = created.updatedAt();

        assertThat(mvc.perform(put("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("After Update", 25))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo("After Update"))
                .hasPathSatisfying("$.capacity", value -> assertThat(value).isEqualTo(25))
                .hasPathSatisfying("$.createdAt", value -> assertThat(value).isEqualTo(created.createdAt()))
                .hasPathSatisfying("$.updatedAt", value -> assertThat(value).isNotEqualTo(createdUpdatedAt));
    }

    @Test
    void eventThatAlreadyStartedCannotBePublished() throws Exception {
        UUID eventId = createDraftEvent("Started " + UUID.randomUUID(), 20).id();
        moveEventTimes(eventId, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/publish", eventId)
                        .headers(organizerHeaders())))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Events that have already started cannot be published"));

        assertThat(eventRepository.findById(eventId).orElseThrow().getStatus()).isEqualTo(EventStatus.DRAFT);
        assertThat(outboxMessage(eventId, "EventPublished")).isEmpty();
    }

    @Test
    void publicListHidesEndedEventsButKeepsOnesInProgress() throws Exception {
        String endedTitle = "Ended " + UUID.randomUUID();
        String inProgressTitle = "In Progress " + UUID.randomUUID();
        UUID ended = createDraftEvent(endedTitle, 20).id();
        UUID inProgress = createDraftEvent(inProgressTitle, 20).id();
        publish(ended);
        publish(inProgress);

        moveEventTimes(ended, Instant.now().minusSeconds(7200), Instant.now().minusSeconds(60));
        moveEventTimes(inProgress, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));

        assertThat(publicEventTitles()).doesNotContain(endedTitle).contains(inProgressTitle);
    }

    @Test
    void draftUpdateDuringPublishWaitsThenIsRejectedAsNotADraft() throws Exception {
        UUID eventId = createDraftEvent("Update While Publishing " + UUID.randomUUID(), 20).id();
        String lateUpdate = eventRequest("Too Late", 25);

        List<MvcTestResult> updates = lockRaces().runWhileLocked(
                () -> eventService.publish(ORGANIZER_ID, eventId),
                1,
                () -> mvc.perform(put("/api/organizer/events/{eventId}", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(lateUpdate)));

        assertThat(updates.getFirst())
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Only draft events can be changed"));
    }

    @Test
    void cancelDuringPublishWaitsThenCancelsThePublishedEvent() throws Exception {
        UUID eventId = createDraftEvent("Cancel While Publishing " + UUID.randomUUID(), 20).id();

        List<Integer> statuses = lockRaces().runWhileLocked(
                () -> eventService.publish(ORGANIZER_ID, eventId),
                1,
                () -> mvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                        .headers(organizerHeaders())).getResponse().getStatus());

        assertThat(statuses).containsExactly(200);
        assertThat(rowStatus(eventId, "EventCancelled")).isEqualTo(OutboxStatus.PENDING);
    }

    private static final String SESSION_STARTS_BEFORE = "A session starts before this time";
    private static final String SESSION_ENDS_AFTER = "A session ends after this time";

    // The session runs from 600 to 1800 seconds after the event start, and the event ends at 3600
    static Stream<Arguments> rangesThatLeaveTheSessionOutside() {
        return Stream.of(
                Arguments.of(700, 3600, Map.of("startsAt", SESSION_STARTS_BEFORE)),
                Arguments.of(0, 1700, Map.of("endsAt", SESSION_ENDS_AFTER)),
                Arguments.of(700, 1700, Map.of("startsAt", SESSION_STARTS_BEFORE, "endsAt", SESSION_ENDS_AFTER)));
    }

    @ParameterizedTest
    @MethodSource("rangesThatLeaveTheSessionOutside")
    void draftDateChangeRejectsSessionsOutsideRange_EVT4(int startOffset, int endOffset, Map<String, String> fields)
            throws Exception {
        String title = "Session Range " + UUID.randomUUID();
        DraftEvent created = createDraftEvent(title, 20);
        addSession(created);

        assertThat(mvc.perform(put("/api/organizer/events/{eventId}", created.id())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Moved", 20, created.startsAt().plusSeconds(startOffset),
                                created.startsAt().plusSeconds(endOffset)))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Validation failed"))
                .hasPathSatisfying("$.fields", value -> assertThat(value).isEqualTo(fields));

        assertThat(eventRepository.findById(created.id()).orElseThrow().getTitle()).isEqualTo(title);
    }

    @Test
    void draftMayStartExactlyAtItsFirstSession_EVT4() throws Exception {
        DraftEvent created = createDraftEvent("Session Boundary " + UUID.randomUUID(), 20);
        addSession(created);

        assertThat(mvc.perform(put("/api/organizer/events/{eventId}", created.id())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest("Moved", 20, created.startsAt().plusSeconds(600),
                                created.startsAt().plusSeconds(1800)))))
                .hasStatusOk();
    }

    private void addSession(DraftEvent event) throws Exception {
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/sessions", event.id())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Inside", event.startsAt()))))
                .hasStatus(HttpStatus.CREATED);
    }

    private MvcTestResult cancel(UUID eventId) {
        return mvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId).headers(organizerHeaders()));
    }
}
