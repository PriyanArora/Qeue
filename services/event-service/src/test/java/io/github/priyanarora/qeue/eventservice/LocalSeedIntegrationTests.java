package io.github.priyanarora.qeue.eventservice;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// The seed runs in its own schema so its rows never reach the shared test schema
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "spring.flyway.schemas=local_seed",
        "spring.datasource.hikari.schema=local_seed"
})
class LocalSeedIntegrationTests extends EventIntegrationTest {
    private static final UUID SEED_ORGANIZER = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1");
    private static final UUID SOLD_OUT_EVENT = UUID.fromString("11111111-1111-1111-1111-111111111005");

    @Test
    void localSeedLoadsOnAFreshDatabase_AUTH15() {
        assertThat(mvc.perform(get("/api/organizer/events").headers(organizerHeaders(SEED_ORGANIZER))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[*].title", value -> assertThat(value).asList().containsExactlyInAnyOrder(
                        "Springfield Java Meetup", "Capital City DevOps Workshop", "Draft Architecture Clinic",
                        "Sold Out Capacity Lab"));

        assertThat(mvc.perform(get("/api/events/{eventId}/registration-types", SOLD_OUT_EVENT)))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[0].name", value -> assertThat(value).isEqualTo("General admission"))
                .hasPathSatisfying("$[0].capacity", value -> assertThat(value).isEqualTo(1));
    }
}
