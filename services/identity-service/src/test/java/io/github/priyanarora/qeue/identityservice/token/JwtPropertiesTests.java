package io.github.priyanarora.qeue.identityservice.token;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class JwtPropertiesTests {
    @EnableConfigurationProperties(JwtProperties.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
            .withPropertyValues("identity.jwt.issuer=qeue-identity", "identity.jwt.audience=qeue-gateway");

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void startupFailsOnNonPositiveExpiry_AUTH18(long minutes) {
        runner.withPropertyValues("identity.jwt.expiration-minutes=" + minutes)
                .run(context -> assertThat(context).getFailure()
                        .rootCause().hasMessage("IDENTITY_JWT_EXPIRATION_MINUTES must be at least 1"));
    }

    @Test
    void expiryOfOneMinuteStarts_AUTH18() {
        runner.withPropertyValues("identity.jwt.expiration-minutes=1")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
