package com.pm.identityservice.token;

import com.pm.identityservice.TestKeys;
import com.pm.identityservice.config.JwtProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TokenIssuerTests {
    @EnableConfigurationProperties(JwtProperties.class)
    @Import(TokenIssuer.class)
    static class Config {
    }

    private static final int SHORT_KEY_BITS = 1024;

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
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

    @ParameterizedTest
    @MethodSource("unreadableKeys")
    void identityRefusesMissingSigningKey_AUTH3(
            String fileName, String content, Class<? extends Throwable> cause, String message) throws IOException {
        Path key = content == null ? keys.resolve(fileName) : writeKey(fileName, content);

        runner.withPropertyValues("identity.jwt.private-key-location=file:" + key)
                .run(context -> assertThat(context).getFailure().rootCause()
                        .isInstanceOf(cause).hasMessageContaining(message));
    }

    static Stream<Arguments> unreadableKeys() {
        return Stream.of(
                Arguments.of("absent.pem", null, FileNotFoundException.class, "absent.pem"),
                Arguments.of("empty.pem", "", IllegalArgumentException.class, "PKCS#8"));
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
