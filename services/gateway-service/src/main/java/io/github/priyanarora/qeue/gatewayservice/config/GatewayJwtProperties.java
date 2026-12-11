package io.github.priyanarora.qeue.gatewayservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gateway.jwt")
public record GatewayJwtProperties(String issuer) {
    public static final String ROLE_CLAIM = "role";
    public static final String NAME_CLAIM = "name";
    public static final String EMAIL_CLAIM = "email";
}
