package io.github.priyanarora.qeue.eventservice.setup;

import io.github.priyanarora.qeue.eventservice.EventIntegrationTest;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.node.ObjectNode;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class SetupCapsIntegrationTests extends EventIntegrationTest {
    private static final int MAX_CAPACITY = 100_000;
    // Each fill adds `count` rows to one event with plain SQL, so the test reaches a cap without that many requests
    private static final Map<String, String> FILL_SQL = Map.of(
            "registration_types", """
                    insert into registration_types (id, event_id, name, description, capacity, active, sort_order,
                        created_at, updated_at)
                    select gen_random_uuid(), ?, 'Type ' || n, 'Filler', 1, true, n, now(), now()
                    from generate_series(1, ?) n""",
            "registration_questions", """
                    insert into registration_questions (id, event_id, question_text, question_type, required,
                        sort_order, active, created_at, updated_at)
                    select gen_random_uuid(), ?, 'Question ' || n, 'TEXT', false, n, true, now(), now()
                    from generate_series(1, ?) n""",
            "sessions", """
                    insert into sessions (id, event_id, title, description, starts_at, ends_at, room_name, capacity,
                        status, created_at, updated_at)
                    select gen_random_uuid(), ?, 'Session ' || n, 'Filler', now(), now() + interval '1 hour',
                        'Room', 1, 'DRAFT', now(), now()
                    from generate_series(1, ?) n""",
            "speakers", """
                    insert into speakers (id, event_id, name, title, organization, bio, created_at, updated_at)
                    select gen_random_uuid(), ?, 'Speaker ' || n, 'Title', 'Org', 'Bio', now(), now()
                    from generate_series(1, ?) n""",
            "surveys", """
                    insert into surveys (id, event_id, title, created_at)
                    select gen_random_uuid(), ?, 'Survey ' || n, now()
                    from generate_series(1, ?) n""");

    @ParameterizedTest
    @ValueSource(strings = {"", "registration-types", "sessions"})
    void capacityAboveMaximumIsRejected_EVT9(String resource) throws Exception {
        DraftEvent event = createDraftEvent("Capacity cap " + UUID.randomUUID(), 20);
        String path = resource.isEmpty()
                ? "/api/organizer/events"
                : "/api/organizer/events/" + event.id() + "/" + resource;

        assertThat(mvc.perform(post(path)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withCapacity(resource, event, MAX_CAPACITY + 1))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.capacity", value -> assertThat(value).isNotNull());

        assertThat(mvc.perform(post(path)
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withCapacity(resource, event, MAX_CAPACITY))))
                .hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @CsvSource({
            "registration-types,     registration_types,     100",
            "registration-questions, registration_questions, 50",
            "sessions,               sessions,               100",
            "speakers,               speakers,               100",
            "surveys,                surveys,                100"
    })
    void setupListRejectsItemBeyondCap_EVT9(String resource, String table, int cap) throws Exception {
        DraftEvent event = createDraftEvent("Child cap " + UUID.randomUUID(), 20);
        jdbcTemplate.update(FILL_SQL.get(table), event.id(), cap);

        assertThat(mvc.perform(post("/api/organizer/events/{eventId}/" + resource, event.id())
                        .headers(organizerHeaders())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(setupBody(resource, event.startsAt()))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).asString().contains(String.valueOf(cap)))
                .doesNotHavePath("$.fields");

        assertThat(jdbcTemplate.queryForObject("select count(*) from " + table + " where event_id = ?",
                Integer.class, event.id()))
                .isEqualTo(cap);
    }

    private String withCapacity(String resource, DraftEvent event, int capacity) throws Exception {
        ObjectNode body = (ObjectNode) objectMapper.readTree(setupBody(resource, event.startsAt()));
        body.put("capacity", capacity);
        return objectMapper.writeValueAsString(body);
    }
}
