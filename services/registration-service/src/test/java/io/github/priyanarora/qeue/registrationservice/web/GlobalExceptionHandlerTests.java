package io.github.priyanarora.qeue.registrationservice.web;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTests {
    private final MockMvcTester mvc = MockMvcTester.of(List.of(new ThrowingController()),
            builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());

    @Test
    void uniqueConstraintHitIsConflictNot500() {
        assertThat(mvc.get().uri("/conflict"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Registration conflicts with an existing record");
    }

    @Test
    void staleRegistrationVersionIsConflictNot500() {
        assertThat(mvc.get().uri("/stale"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Registration was changed by another request, try again");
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
    }
}
