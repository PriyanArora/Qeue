package com.pm.identityservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class JwtPropertiesTests {
    @EnableConfigurationProperties(JwtProperties.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
            .withPropertyValues("identity.jwt.issuer=qeue-identity", "identity.jwt.expiration-minutes=60");

    @Test
    void secretShorterThan32BytesFailsStartup() {
        runner.withPropertyValues("identity.jwt.secret=" + "a".repeat(31))
                .run(context -> assertThat(context).getFailure()
                        .rootCause().hasMessage("IDENTITY_JWT_SECRET must be at least 32 bytes"));
    }

    @Test
    void secretOf32BytesStarts() {
        runner.withPropertyValues("identity.jwt.secret=" + "a".repeat(32))
                .run(context -> assertThat(context).hasNotFailed());
    }
}
