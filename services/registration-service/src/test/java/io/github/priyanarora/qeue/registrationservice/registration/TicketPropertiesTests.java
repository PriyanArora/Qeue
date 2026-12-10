package io.github.priyanarora.qeue.registrationservice.registration;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class TicketPropertiesTests {
    @EnableConfigurationProperties(TicketProperties.class)
    static class Config {
    }

    private static final String SHORT_SECRET = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String SECRET_OF_32_BYTES = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    // 11 characters of 3 bytes each, so 33 bytes in UTF-8
    private static final String MULTI_BYTE_SECRET = "€€€€€€€€€€€";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class);

    @ParameterizedTest
    @ValueSource(strings = {SHORT_SECRET, ""})
    void startupFailsOnShortTicketSecret_AUTH3(String secret) {
        runner.withPropertyValues("qeue.ticket.secret=" + secret)
                .run(context -> assertThat(context).getFailure()
                        .rootCause().hasMessage("REGISTRATION_TICKET_SECRET must be at least 32 bytes"));
    }

    @ParameterizedTest
    @ValueSource(strings = {SECRET_OF_32_BYTES, MULTI_BYTE_SECRET})
    void ticketSecretOf32BytesStarts_AUTH3(String secret) {
        runner.withPropertyValues("qeue.ticket.secret=" + secret)
                .run(context -> assertThat(context).hasNotFailed());
    }
}
