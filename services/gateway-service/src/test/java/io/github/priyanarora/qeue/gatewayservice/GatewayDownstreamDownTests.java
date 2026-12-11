package io.github.priyanarora.qeue.gatewayservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// Port 1 refuses connections, standing in for a service that is down.
@SpringBootTest(properties = {
        "EVENT_SERVICE_URL=http://localhost:1",
        "gateway.jwt.issuer=test-issuer"
})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class GatewayDownstreamDownTests {
    @Autowired
    private MockMvcTester mvc;

    @DynamicPropertySource
    static void publicKey(DynamicPropertyRegistry registry) {
        registry.add("IDENTITY_JWT_PUBLIC_KEY", TestKeys::base64PublicPem);
    }

    @Test
    void unreachableServiceGivesBadGatewayProblem() throws Exception {
        assertThat(mvc.perform(get("/api/events")))
                .hasStatus(HttpStatus.BAD_GATEWAY)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .hasPathSatisfying("$.detail", value -> assertThat(value).isEqualTo("Downstream service unavailable"));
    }

    @Test
    void downstreamFailureLogsRouteAndRequestId_OBS5(CapturedOutput output) {
        MvcTestResult result = mvc.perform(get("/api/events"));
        assertThat(result).hasStatus(HttpStatus.BAD_GATEWAY);
        String requestId = result.getResponse().getHeader("X-Request-ID");

        assertThat(output.getAll().lines().filter(line -> line.contains("action=downstream_unavailable")))
                .singleElement()
                .satisfies(line -> assertThat(line)
                        .contains("\"level\":\"WARN\"")
                        .contains("route=event method=GET path=/api/events")
                        .contains("\"requestId\":\"" + requestId + "\""));
    }
}
