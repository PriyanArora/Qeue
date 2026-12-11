package io.github.priyanarora.qeue.identityservice.web;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTests {
    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    void putsTheGatewayIdInTheLogContextDuringTheRequestOnly() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();

        filter.doFilter(requestWith("abc-123"), new MockHttpServletResponse(), chainRecordingMdc(seen));

        assertThat(seen.get()).isEqualTo("abc-123");
        assertThat(MDC.get("requestId")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "has space",
            "evil\"quote",
            "too-long-too-long-too-long-too-long-too-long-too-long-too-long-too-long"})
    void replacesAnUnsafeIdWithAGeneratedOne(String unsafe) throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();

        filter.doFilter(requestWith(unsafe), new MockHttpServletResponse(), chainRecordingMdc(seen));

        assertThat(seen.get()).isNotEqualTo(unsafe).matches("[A-Za-z0-9-]{36}");
    }

    private static MockHttpServletRequest requestWith(String requestId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Request-ID", requestId);
        return request;
    }

    private static FilterChain chainRecordingMdc(AtomicReference<String> seen) {
        return (request, response) -> seen.set(MDC.get("requestId"));
    }
}
