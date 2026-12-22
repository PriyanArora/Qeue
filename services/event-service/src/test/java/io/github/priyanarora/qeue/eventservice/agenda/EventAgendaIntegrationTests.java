package io.github.priyanarora.qeue.eventservice.agenda;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class EventAgendaIntegrationTests extends EventIntegrationTest {
    @Test
    void deletingSpeakerRemovesItsSessionLinks_EVT8() throws Exception {
        DraftEvent event = createDraftEvent("Speaker Cascade " + UUID.randomUUID(), 20);
        String speakerId = createSpeaker(event.id(), "Cascading Speaker");
        createSession(event.id(), event.startsAt(), speakerId);

        jdbcTemplate.update("delete from speakers where id = ?", UUID.fromString(speakerId));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/sessions", event.id())
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[0].speakers.length()", value -> assertThat(value).isEqualTo(0));
    }

    @Test
    void sessionEndBeforeStartIsReportedUnderEndsAt_ERR11() throws Exception {
        DraftEvent eventResponse = createDraftEvent("Session Order " + UUID.randomUUID(), 20);
        UUID eventId = eventResponse.id();
        Instant eventStart = eventResponse.startsAt();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Backwards Session",
                                "description", "Ends before it starts",
                                "startsAt", eventStart.plusSeconds(1800),
                                "endsAt", eventStart.plusSeconds(600),
                                "roomName", "Main room",
                                "capacity", 20,
                                "status", "PUBLISHED",
                                "speakerIds", List.of()
                        )))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.fields.endsAt",
                        value -> assertThat(value).isEqualTo("End time must be after start time"));
    }

    @Test
    void rejectsSessionOutsideEventTimeRange() throws Exception {
        DraftEvent eventResponse = createDraftEvent("Session Validation " + UUID.randomUUID(), 20);
        UUID eventId = eventResponse.id();
        Instant eventEnd = eventResponse.endsAt();

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Late Session",
                                "description", "Outside event",
                                "startsAt", eventEnd.plusSeconds(600),
                                "endsAt", eventEnd.plusSeconds(1800),
                                "roomName", "Main room",
                                "capacity", 20,
                                "status", "PUBLISHED",
                                "speakerIds", List.of()
                        )))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Session must be inside event time range"));
    }

    @Test
    void sessionCannotUseAnotherEventsSpeaker() throws Exception {
        DraftEvent created = createDraftEvent("Own Speakers " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        UUID otherEventId = createDraftEvent("Other Speakers " + UUID.randomUUID(), 20).id();
        String foreignSpeakerId = createSpeaker(otherEventId, "Foreign Speaker");

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Borrowed Speaker", created.startsAt(), foreignSpeakerId))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Every session speaker must belong to the event"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())))
                .bodyJson()
                .hasPathSatisfying("$.length()", value -> assertThat(value).isEqualTo(0));
    }

    @Test
    void updatingSessionThatKeepsItsSpeakerSucceeds() throws Exception {
        DraftEvent eventResponse = createDraftEvent("Session Update " + UUID.randomUUID(), 20);
        UUID eventId = eventResponse.id();
        Instant eventStart = eventResponse.startsAt();
        String speakerId = createSpeaker(eventId, "Grace Hopper");
        String sessionId = createSession(eventId, eventStart, speakerId);

        assertThat(mvc.perform(put("/api/organizer/events/{eventId}/sessions/{sessionId}", eventId, sessionId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Renamed Session", eventStart, speakerId))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo("Renamed Session"))
                .hasPathSatisfying("$.speakers.length()", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$.speakers[0].name", value -> assertThat(value).isEqualTo("Grace Hopper"));
    }

    @Test
    void runningSessionCanBeEdited_EVT5() throws Exception {
        DraftEvent created = createDraftEvent("Running Session " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        String speakerId = createSpeaker(eventId, "Grace Hopper");
        String sessionId = createSession(eventId, created.startsAt(), speakerId);
        publish(eventId);
        Instant now = Instant.now();
        moveEventTimes(eventId, now.minusSeconds(3600), now.plusSeconds(3600));

        assertThat(mvc.perform(put("/api/organizer/events/{eventId}/sessions/{sessionId}", eventId, sessionId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionRequest("Running Late", now.minusSeconds(1200), speakerId))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.title", value -> assertThat(value).isEqualTo("Running Late"));
    }

    @Test
    void updateSpeakerChangesTheSpeaker_ERR8() throws Exception {
        DraftEvent event = createDraftEvent("Speaker Update " + UUID.randomUUID(), 20);
        String speakerId = createSpeaker(event.id(), "Ada Lovelace");

        assertThat(mvc.perform(put("/api/organizer/events/{eventId}/speakers/{speakerId}", event.id(), speakerId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody("speakers", event.startsAt()))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.id", value -> assertThat(value).isEqualTo(speakerId))
                .hasPathSatisfying("$.name", value -> assertThat(value).isEqualTo("Changed"));
    }

    @Test
    void listPublicSpeakersShowsPublishedEventSpeakers_ERR8() throws Exception {
        DraftEvent created = createDraftEvent("Public Speakers " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        createSession(eventId, created.startsAt(), createSpeaker(eventId, "Katherine Johnson"));
        publish(eventId);

        assertThat(mvc.perform(get("/api/events/{eventId}/speakers", eventId)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.length()", value -> assertThat(value).isEqualTo(1))
                .hasPathSatisfying("$[0].name", value -> assertThat(value).isEqualTo("Katherine Johnson"));
    }

    @Test
    void sessionSpeakersCarryOnlyIdAndName_EVT10() throws Exception {
        DraftEvent created = createDraftEvent("Session Speakers " + UUID.randomUUID(), 20);
        String speakerId = createSpeaker(created.id(), "Annie Easley");
        createSession(created.id(), created.startsAt(), speakerId);
        publish(created.id());

        assertThat(mvc.perform(get("/api/events/{eventId}/sessions", created.id())))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$[0].speakers[0]").asMap()
                .containsOnly(entry("id", speakerId), entry("name", "Annie Easley"));
    }

    @Test
    void publicSpeakersOnlyFromPublishedSessions_EVT6() throws Exception {
        DraftEvent created = createDraftEvent("Speaker Visibility " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        String shown = createSpeaker(eventId, "Dorothy Vaughan");
        String draftOnly = createSpeaker(eventId, "Mary Jackson");
        createSpeaker(eventId, "Unscheduled Speaker");
        createSession(eventId, created.startsAt(), shown);
        createSession(eventId, created.startsAt(), shown);
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Draft Session",
                                "description", "Not announced yet",
                                "startsAt", created.startsAt().plusSeconds(600),
                                "endsAt", created.startsAt().plusSeconds(1800),
                                "roomName", "Side room",
                                "capacity", 20,
                                "status", "DRAFT",
                                "speakerIds", List.of(draftOnly))))))
                .hasStatus(HttpStatus.CREATED);
        publish(eventId);

        assertThat(mvc.perform(get("/api/events/{eventId}/speakers", eventId)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[*].name",
                        value -> assertThat(value).asArray().containsExactly("Dorothy Vaughan"));
    }

    @Test
    void deletingSpeakerAssignedToSessionRemovesItFromTheSession() throws Exception {
        DraftEvent eventResponse = createDraftEvent("Speaker Delete " + UUID.randomUUID(), 20);
        UUID eventId = eventResponse.id();
        Instant eventStart = eventResponse.startsAt();
        String speakerId = createSpeaker(eventId, "Alan Turing");
        createSession(eventId, eventStart, speakerId);

        assertThat(mvc.perform(delete("/api/organizer/events/{eventId}/speakers/{speakerId}", eventId, speakerId)
                        .headers(organizerHeaders())))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/sessions", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[0].speakers.length()", value -> assertThat(value).isEqualTo(0));
    }

    @Test
    void unknownSpeakerDetailNamesWhatIsMissing() throws Exception {
        UUID eventId = createDraftEvent("Missing Speaker " + UUID.randomUUID(), 20).id();

        UUID unknownSpeakerId = UUID.randomUUID();

        assertThat(mvc.perform(delete("/api/organizer/events/{eventId}/speakers/{speakerId}", eventId, unknownSpeakerId)
                        .headers(organizerHeaders())))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Speaker not found"));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "POST,   /speakers,      speakers",
            "PUT,    /speakers/{id}, speakers",
            "DELETE, /speakers/{id}, speakers",
            "POST,   /sessions,      sessions",
            "PUT,    /sessions/{id}, sessions",
            "DELETE, /sessions/{id}, sessions",
            "POST,   /surveys,       surveys"
    })
    void cancelledEventRejectsAgendaAndSurveyWrites(HttpMethod method, String subPath, String resource)
            throws Exception {
        DraftEvent created = createDraftEvent("Cancelled Setup " + UUID.randomUUID(), 20);
        UUID eventId = created.id();
        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/cancel", eventId)
                        .headers(organizerHeaders())))
                .hasStatusOk();

        assertThat(mvc.perform(request(method, "/api/organizer/events/{eventId}" + subPath, eventId, UUID.randomUUID())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody(resource, created.startsAt()))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .hasPathSatisfying("$.detail",
                        value -> assertThat(value).isEqualTo("Cancelled events cannot be changed"));

        assertThat(mvc.perform(get("/api/organizer/events/{eventId}/" + resource, eventId)
                        .headers(organizerHeaders())))
                .bodyJson()
                .hasPathSatisfying("$.length()", value -> assertThat(value).isEqualTo(0));
    }

    @Test
    void sessionWriteWaitsForAnInFlightCancelAndIsThenRejected() throws Exception {
        DraftEvent created = createDraftEvent("Racing Cancel " + UUID.randomUUID(), 20);
        String lateSession = sessionRequest("Too Late", created.startsAt());

        List<Integer> statuses = lockRaces().runWhileLocked(
                () -> eventService.cancel(ORGANIZER_ID, created.id()),
                1,
                () -> mvc.perform(post("/api/organizer/events/{eventId}/sessions", created.id())
                                .headers(organizerHeaders())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(lateSession))
                        .getResponse().getStatus());

        assertThat(statuses).containsExactly(409);
    }
}
