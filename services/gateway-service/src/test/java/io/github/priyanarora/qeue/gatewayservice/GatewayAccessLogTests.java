package io.github.priyanarora.qeue.gatewayservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayAccessLogTests {
    private static final String ACCESS_LOG = "stdout";
    private static final String LIVENESS = "/actuator/health/liveness";

    @Test
    void managementRequestsShareTheAccessLog_OBS5(@TempDir Path logDirectory) throws Exception {
        SpringApplicationBuilder gateway = new SpringApplicationBuilder(GatewayServiceApplication.class);

        try (ConfigurableApplicationContext context = gateway.run(
                "--server.port=0",
                "--management.server.port=0",
                "--server.tomcat.accesslog.directory=" + logDirectory,
                "--IDENTITY_JWT_PUBLIC_KEY=" + TestKeys.base64PublicPem());
             HttpClient client = HttpClient.newHttpClient()) {
            String managementPort = context.getEnvironment().getProperty("local.management.port");
            URI liveness = URI.create("http://localhost:" + managementPort + LIVENESS);
            client.send(HttpRequest.newBuilder(liveness).build(), HttpResponse.BodyHandlers.discarding());
        }

        assertThat(logDirectory.resolve(ACCESS_LOG)).content().contains("\"url.path\":\"" + LIVENESS + "\"");
        assertThat(logDirectory.resolve("management_" + ACCESS_LOG)).doesNotExist();
    }
}
