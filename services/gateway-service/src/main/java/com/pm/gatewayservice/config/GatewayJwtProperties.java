package com.pm.gatewayservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;

@ConfigurationProperties(prefix = "gateway.jwt")
public record GatewayJwtProperties(
        String secret,
        String issuer
) {
    // HS256 needs a key of at least 256 bits (AUTH-3).
    public GatewayJwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("IDENTITY_JWT_SECRET must be at least 32 bytes");
        }
    }
}
