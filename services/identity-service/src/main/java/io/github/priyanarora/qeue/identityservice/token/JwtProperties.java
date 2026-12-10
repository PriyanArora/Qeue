package io.github.priyanarora.qeue.identityservice.token;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;

@ConfigurationProperties(prefix = "identity.jwt")
public record JwtProperties(
        Resource privateKeyLocation,
        String issuer,
        String audience,
        long expirationMinutes
) {
    public static final long MIN_EXPIRATION_MINUTES = 1;

    public JwtProperties {
        if (expirationMinutes < MIN_EXPIRATION_MINUTES) {
            throw new IllegalArgumentException("IDENTITY_JWT_EXPIRATION_MINUTES must be at least 1");
        }
    }
}
