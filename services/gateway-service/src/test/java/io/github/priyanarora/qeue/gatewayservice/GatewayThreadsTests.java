package io.github.priyanarora.qeue.gatewayservice;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayThreadsTests {
    private static final String LIVENESS = "/actuator/health/liveness";

    @Test
    void gatewayServesRequestsOnVirtualThreads_PLT23() throws Exception {
        AtomicBoolean servedOnVirtualThread = new AtomicBoolean();
        Filter threadRecorder = (request, response, chain) -> {
            servedOnVirtualThread.set(Thread.currentThread().isVirtual());
            chain.doFilter(request, response);
        };
        SpringApplicationBuilder gateway = new SpringApplicationBuilder(GatewayServiceApplication.class)
                .initializers(context -> context.getBeanFactory().registerSingleton("threadRecorder", threadRecorder));

        try (ConfigurableApplicationContext context = gateway.run(
                "--server.port=0",
                "--IDENTITY_JWT_PUBLIC_KEY=" + TestKeys.base64PublicPem());
             HttpClient client = HttpClient.newHttpClient()) {
            String port = context.getEnvironment().getProperty("local.server.port");
            URI liveness = URI.create("http://localhost:" + port + LIVENESS);
            client.send(HttpRequest.newBuilder(liveness).build(), HttpResponse.BodyHandlers.discarding());
        }

        assertThat(servedOnVirtualThread).isTrue();
    }
}
