package io.github.priyanarora.qeue.identityservice.account;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;
import io.github.priyanarora.qeue.identityservice.LockRaces;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class PasswordChangeIntegrationTests extends IdentityIntegrationTest {
    private static final String NEW_PASSWORD = "BrandNewPassword7!";
    private static final String RESET_PASSWORD = "OwnersNewPassword8!";
    private static final String WRONG_PASSWORD = "WrongPassword1!";
    private static final String WRONG_PASSWORD_DETAIL = "Wrong password.";
    private static final String RESET_PAYLOAD = "select payload_json from identity_outbox_messages "
            + "where aggregate_id = ? and event_type = 'PasswordResetRequested'";
    private static final Duration LOCK = Duration.ofMinutes(15);
    private static final int MAX_FAILURES = 10;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void changePasswordNeedsTheCurrentPassword_AUTH35() {
        String email = randomEmail("change");
        UUID userId = createVerifiedUser(email, "Change User", "ATTENDEE");

        assertThat(change(userId, email, PASSWORD, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(login(email, NEW_PASSWORD)).hasStatusOk();
        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void wrongCurrentPasswordCountsTowardLockout_AUTH35() {
        String email = randomEmail("change-wrong");
        UUID userId = createVerifiedUser(email, "Wrong User", "ORGANIZER");

        for (int attempt = 0; attempt < MAX_FAILURES; attempt++) {
            assertThat(change(userId, email, WRONG_PASSWORD, NEW_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST)
                    .bodyJson()
                    .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(WRONG_PASSWORD_DETAIL));
        }

        assertThat(login(email, PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void lockedAccountCannotChangePassword_AUTH35() {
        String email = randomEmail("change-locked");
        UUID userId = createVerifiedUser(email, "Locked User", "ATTENDEE");

        for (int attempt = 0; attempt < MAX_FAILURES; attempt++) {
            assertThat(login(email, WRONG_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        assertThat(change(userId, email, PASSWORD, NEW_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST);
        CLOCK.add(LOCK);
        assertThat(login(email, NEW_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void changeChecksThePasswordPolicy_AUTH35() {
        String email = randomEmail("change-weak");
        UUID userId = createVerifiedUser(email, "Weak User", "ATTENDEE");

        assertThat(change(userId, email, PASSWORD, "short")).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.fields.newPassword",
                        value -> assertThat(value).isEqualTo("Password must be between 15 and 64 characters"));
        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void changeKeepsTheEmailedResetLinkWorking_AUTH37() {
        String email = randomEmail("change-keeps");
        UUID userId = createVerifiedUser(email, "Keeps User", "ATTENDEE");
        String resetLink = requestReset(email, userId);

        // Whoever knows the password cannot block the owner's reset by changing it
        assertThat(change(userId, email, PASSWORD, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(reset(resetLink, RESET_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(login(email, NEW_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(login(email, RESET_PASSWORD)).hasStatusOk();
    }

    @Test
    void changeRacingAResetNeverOverwritesIt_AUTH35() {
        String email = randomEmail("change-race");
        UUID userId = createVerifiedUser(email, "Racing User", "ATTENDEE");
        String resetLink = requestReset(email, userId);
        LockRaces races = new LockRaces(transactionTemplate, jdbcTemplate);

        // The reset holds the user row uncommitted, so the change checks the old password and then waits
        List<MvcTestResult> changes = races.runWhileLocked(
                () -> assertThat(reset(resetLink, RESET_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT),
                1,
                () -> change(userId, email, PASSWORD, NEW_PASSWORD));

        assertThat(changes.getFirst()).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo(WRONG_PASSWORD_DETAIL));
        assertThat(login(email, NEW_PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(login(email, RESET_PASSWORD)).hasStatusOk();
    }

    private String requestReset(String email, UUID userId) {
        assertThat(mvc.perform(post("/api/auth/password/forgot")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email)))))
                .hasStatus(HttpStatus.ACCEPTED);
        return objectMapper.readTree(jdbcTemplate.queryForObject(RESET_PAYLOAD, String.class, userId))
                .get("token").asText();
    }

    private MvcTestResult reset(String token, String password) {
        return mvc.perform(post("/api/auth/password/reset")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token, "password", password))));
    }

    // The gateway sets these headers from the verified token
    private MvcTestResult change(UUID userId, String email, String currentPassword, String newPassword) {
        return mvc.perform(post("/api/auth/password/change")
                .header("X-User-Id", userId)
                .header("X-User-Email", email)
                .header("X-User-Name", "Signed In")
                .header("X-User-Role", "ATTENDEE")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "currentPassword", currentPassword,
                        "newPassword", newPassword))));
    }

    private MvcTestResult login(String email, String password) {
        return mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginRequest(email, password)));
    }
}
