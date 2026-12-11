package io.github.priyanarora.qeue.identityservice.web;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTests extends IdentityIntegrationTest {
    private final MockMvcTester throwing = MockMvcTester.of(List.of(new ThrowingController()),
            builder -> builder.setControllerAdvice(new GlobalExceptionHandler()).build());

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
        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("boom");
        }
    }
}
