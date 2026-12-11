package io.github.priyanarora.qeue.identityservice.account;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Single-use account tokens, stored only as SHA-256 hashes, one live token per user and purpose. */
@Component
public class AccountTokens {
    private static final int TOKEN_BYTES = 32;
    private static final Duration LIFETIME = Duration.ofHours(24);
    private static final Base64.Encoder TOKEN_TEXT = Base64.getUrlEncoder().withoutPadding();
    // Locks the user row so two issues for one user run one after the other
    private static final String LOCK_USER = "SELECT id FROM identity_users WHERE id = :userId FOR UPDATE";
    private static final String DELETE_EARLIER =
            "DELETE FROM account_tokens WHERE user_id = :userId AND purpose = :purpose";
    // One conditional statement, so a token is consumed at most once even under a race
    private static final String CONSUME = """
            UPDATE account_tokens SET used_at = :now
            WHERE token_hash = :tokenHash AND purpose = :purpose AND used_at IS NULL AND expires_at > :now
            RETURNING user_id
            """;
    private static final String DELETE_EXPIRED = "DELETE FROM account_tokens WHERE expires_at <= :now";
    private static final String INSERT = """
            INSERT INTO account_tokens (id, user_id, purpose, token_hash, expires_at)
            VALUES (:id, :userId, :purpose, :tokenHash, :expiresAt)
            """;

    private final JdbcClient jdbc;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public AccountTokens(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** A raw token handed out once, with the id its stored hash row keeps. */
    public record IssuedToken(UUID id, String token) {
    }

    /** Replaces the user's earlier token of this purpose, inside the caller's transaction. */
    public IssuedToken issue(UUID userId, TokenPurpose purpose) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        IssuedToken issued = new IssuedToken(UUID.randomUUID(), TOKEN_TEXT.encodeToString(bytes));
        jdbc.sql(LOCK_USER).param("userId", userId).query(UUID.class).single();
        jdbc.sql(DELETE_EARLIER).param("userId", userId).param("purpose", purpose.name()).update();
        jdbc.sql(INSERT)
                .param("id", issued.id())
                .param("userId", userId)
                .param("purpose", purpose.name())
                .param("tokenHash", hash(issued.token()))
                .param("expiresAt", utc(clock.instant().plus(LIFETIME)))
                .update();
        return issued;
    }

    /** Marks the token used and returns its user, or empty when it is used, expired or unknown. */
    public Optional<UUID> consume(String token, TokenPurpose purpose) {
        return jdbc.sql(CONSUME)
                .param("now", utc(clock.instant()))
                .param("tokenHash", hash(token))
                .param("purpose", purpose.name())
                .query(UUID.class)
                .optional();
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    public void deleteExpired() {
        jdbc.sql(DELETE_EXPIRED).param("now", utc(clock.instant())).update();
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
