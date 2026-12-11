package io.github.priyanarora.qeue.gatewayservice;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// Port 1 refuses connections, standing in for a service that is down, and registration answers too slowly.
@SpringBootTest(properties = {
        "EVENT_SERVICE_URL=http://localhost:1",
        "spring.http.clients.read-timeout=1s",
        "gateway.jwt.issuer=test-issuer"
})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class GatewayDownstreamDownTests {
    private static final Duration SLOW_ANSWER = Duration.ofSeconds(3);
    private static final HttpServer slowRegistration = slowServer();

    @Autowired
    private MockMvcTester mvc;

    @DynamicPropertySource
    static void publicKey(DynamicPropertyRegistry registry) {
        registry.add("IDENTITY_JWT_PUBLIC_KEY", TestKeys::base64PublicPem);
        registry.add("REGISTRATION_SERVICE_URL",
                () -> "http://localhost:" + slowRegistration.getAddress().getPort());
    }

    @AfterAll
    static void stopSlowServer() {
        slowRegistration.stop(0);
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
    void slowServiceGivesBadGatewayProblem_ERR3() throws Exception {
        assertThat(mvc.perform(get("/api/events/{eventId}/availability", UUID.randomUUID())))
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

    // Answers every request only after the gateway's read timeout has passed
    private static HttpServer slowServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                sleep(SLOW_ANSWER);
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
