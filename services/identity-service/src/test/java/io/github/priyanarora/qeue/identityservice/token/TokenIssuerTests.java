package io.github.priyanarora.qeue.identityservice.token;

import io.github.priyanarora.qeue.identityservice.TestKeys;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;

class TokenIssuerTests {
    @EnableConfigurationProperties(JwtProperties.class)
    @Import(TokenIssuer.class)
    static class Config {
    }

    private static final int SHORT_KEY_BITS = 1024;

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withPropertyValues(
                    "identity.jwt.issuer=qeue-identity",
                    "identity.jwt.audience=qeue-gateway",
                    "identity.jwt.expiration-minutes=60");

    @TempDir
    private Path keys;

    @Test
    void identityRefusesShortSigningKey_AUTH3() throws IOException {
        Path key = writeKey("short.pem", TestKeys.privatePem(TestKeys.generate(SHORT_KEY_BITS).getPrivate()));

        runner.withPropertyValues("identity.jwt.private-key-location=file:" + key)
                .run(context -> assertThat(context).getFailure()
                        .rootCause().hasMessage("IDENTITY_JWT_PRIVATE_KEY must be an RSA key of at least 2048 bits"));
    }

    @Test
    void identityRefusesMissingSigningKey_AUTH3() {
        Path key = keys.resolve("absent.pem");

        runner.withPropertyValues("identity.jwt.private-key-location=file:" + key)
                .run(context -> assertThat(context).getFailure().rootCause()
                        .isInstanceOf(FileNotFoundException.class).hasMessageContaining("absent.pem"));
    }

    @Test
    void identityRefusesEmptySigningKey_AUTH3() throws IOException {
        Path key = writeKey("empty.pem", "");

        runner.withPropertyValues("identity.jwt.private-key-location=file:" + key)
                .run(context -> assertThat(context).getFailure().rootCause()
                        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("PKCS#8"));
    }

    @Test
    void identityStartsWith2048BitKey_AUTH3() throws IOException {
        Path key = writeKey("ok.pem", TestKeys.privatePem(TestKeys.generate(TestKeys.KEY_BITS).getPrivate()));

        runner.withPropertyValues("identity.jwt.private-key-location=file:" + key)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(TokenIssuer.class));
    }

    private Path writeKey(String name, String pem) throws IOException {
        return Files.writeString(keys.resolve(name), pem);
    }
}
