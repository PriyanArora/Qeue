package io.github.priyanarora.qeue.registrationservice.web;

import io.github.priyanarora.qeue.registrationservice.RegistrationIntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTests extends RegistrationIntegrationTest {
    private final MockMvcTester throwing = MockMvcTester.of(List.of(new ThrowingController()),
            builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());

    @Test
    void uniqueConstraintHitIsConflictNot500() {
        assertThat(throwing.get().uri("/conflict"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Registration conflicts with an existing record");
    }

    @Test
    void staleRegistrationVersionIsConflictNot500() {
        assertThat(throwing.get().uri("/stale"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Registration was changed by another request, try again");
    }

    @Test
    void unexpectedErrorReturnsProblem_ERR8() {
        MvcTestResult result = throwing.get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertMatchesDefaultProblem(result.getResponse());
    }

    @RestController
    static class ThrowingController {
        @GetMapping("/conflict")
        void conflict() {
            throw new DataIntegrityViolationException("duplicate key value violates unique constraint");
        }

        @GetMapping("/stale")
        void stale() {
            throw new ObjectOptimisticLockingFailureException("Registration", "id");
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("boom");
        }
    }
}
