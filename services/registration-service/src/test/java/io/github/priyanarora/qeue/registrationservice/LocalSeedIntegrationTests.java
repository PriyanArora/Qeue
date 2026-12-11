package io.github.priyanarora.qeue.registrationservice;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// The seed runs in its own schema so its rows never reach the shared test schema
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "spring.flyway.schemas=local_seed",
        "spring.datasource.hikari.schema=local_seed"
})
class LocalSeedIntegrationTests extends RegistrationIntegrationTest {
    private static final UUID SEED_ATTENDEE = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbb1");
    private static final UUID SOLD_OUT_EVENT = UUID.fromString("11111111-1111-1111-1111-111111111005");
    private static final String CONFIRMED_ROWS =
            "select count(*) from registrations where event_id = ? and status = 'CONFIRMED'";
    private static final String COUNTS = "select confirmed_count, capacity from event_inventory where event_id = ? "
            + "union all select confirmed_count, capacity from registration_type_inventory where event_id = ?";

    @Test
    void localSeedLoadsOnAFreshDatabase_AUTH15() {
        int confirmedRows = jdbcTemplate.queryForObject(CONFIRMED_ROWS, int.class, SOLD_OUT_EVENT);
        List<List<Integer>> counts = jdbcTemplate.query(COUNTS,
                (row, index) -> List.of(row.getInt("confirmed_count"), row.getInt("capacity")),
                SOLD_OUT_EVENT, SOLD_OUT_EVENT);

        assertThat(counts).containsExactly(List.of(confirmedRows, 1), List.of(confirmedRows, 1));
        assertThat(register(SOLD_OUT_EVENT, SEED_ATTENDEE, "attendee@qeue.local", "seed-sold-out", List.of()))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Event is sold out");
    }
}
