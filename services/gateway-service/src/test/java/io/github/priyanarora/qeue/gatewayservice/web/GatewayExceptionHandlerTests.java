package io.github.priyanarora.qeue.gatewayservice.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayExceptionHandlerTests {
    private static final String SECRET = "secret internal state";
    // SQL with another user's data, which a 500 body must never echo
    private static final String LEAKED_SQL = "select password_hash from users where email = 'other@example.com'";

    @Test
    void gatewayUnexpectedErrorIsProblemDetail_ERR12() {
        MockMvcTester mvc = MockMvcTester.of(List.of(new ThrowingController()),
                builder -> builder.setControllerAdvice(new GatewayExceptionHandler()).build());

        MvcTestResult result = mvc.get().uri("/boom").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertThat(result).bodyText().doesNotContain(SECRET);
    }

    @Test
    void unexpectedErrorIsGenericProblem_ERR4() {
        MockMvcTester mvc = MockMvcTester.of(List.of(new ThrowingController()),
                builder -> builder.setControllerAdvice(new GatewayExceptionHandler()).build());

        MvcTestResult result = mvc.get().uri("/sql").exchange();

        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson()
                .extractingPath("$.detail").isEqualTo("Unexpected server error");
        assertThat(result).bodyText().doesNotContain(LEAKED_SQL).doesNotContain("Exception");
    }

    @RestController
    static class ThrowingController {
        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException(SECRET);
        }

        @GetMapping("/sql")
        void sql() {
            throw new IllegalStateException(LEAKED_SQL);
        }
    }
}
