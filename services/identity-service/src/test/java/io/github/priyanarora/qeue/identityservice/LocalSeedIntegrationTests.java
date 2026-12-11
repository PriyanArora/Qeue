package io.github.priyanarora.qeue.identityservice;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// The seed runs in its own schema so its users never reach the shared test schema
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "spring.flyway.schemas=local_seed",
        "spring.datasource.hikari.schema=local_seed"
})
class LocalSeedIntegrationTests extends IdentityIntegrationTest {
    private static final String SEED_PASSWORD = "LocalDevPassword1!";

    @ParameterizedTest
    @ValueSource(strings = {"organizer@qeue.local", "attendee@qeue.local"})
    void localSeedLoadsAndSeedUserCanLogIn_AUTH15(String email) {
        assertThat(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest(email, SEED_PASSWORD))))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.email", value -> assertThat(value).isEqualTo(email));
    }
}
