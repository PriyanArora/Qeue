package io.github.priyanarora.qeue.registrationservice.registration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;

@ConfigurationProperties(prefix = "qeue.ticket")
public record TicketProperties(String secret) {
    public static final int MIN_SECRET_BYTES = 32;

    // HMAC-SHA256 needs a key of at least 256 bits
    public TicketProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("REGISTRATION_TICKET_SECRET must be at least 32 bytes");
        }
    }
}
