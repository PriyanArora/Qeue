package io.github.priyanarora.qeue.identityservice.web;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;
import io.github.priyanarora.qeue.identityservice.user.User;
import io.github.priyanarora.qeue.identityservice.user.UserRepository;
import io.github.priyanarora.qeue.identityservice.user.UserRole;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTests extends IdentityIntegrationTest {
    @Autowired
    private UserRepository users;

    @Test
    void unexpectedErrorReturnsProblem_ERR8() {
        MvcTestResult result = throwing(user -> { }).get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertMatchesDefaultProblem(result.getResponse());
    }

    static Stream<Named<Consumer<User>>> invalidUsers() {
        return Stream.of(
                Named.of("CHECK: mixed-case email",
                        user -> user.setEmail("Mixed-" + UUID.randomUUID() + "@Example.com")),
                Named.of("NOT NULL: no display name", user -> user.setDisplayName(null)));
    }

    @ParameterizedTest
    @MethodSource("invalidUsers")
    void checkViolationIsServerErrorNotConflict_ERR3(Consumer<User> breakUser) {
        assertThat(throwing(breakUser).post().uri("/save-invalid").exchange())
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
    }

    private MockMvcTester throwing(Consumer<User> breakUser) {
        return MockMvcTester.of(List.of(new ThrowingController(users, breakUser)),
                builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());
    }

    @RestController
    static class ThrowingController {
        private final UserRepository users;
        private final Consumer<User> breakUser;

        ThrowingController(UserRepository users, Consumer<User> breakUser) {
            this.users = users;
            this.breakUser = breakUser;
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("boom");
        }

        @PostMapping("/save-invalid")
        void saveInvalid() {
            User user = new User();
            user.setEmail("valid-" + UUID.randomUUID() + "@example.com");
            user.setPasswordHash("hash");
            user.setDisplayName("Invalid Row");
            user.setRole(UserRole.ATTENDEE);
            breakUser.accept(user);
            users.save(user);
        }
    }
}
