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
    private static final Base64.Encoder TOKEN_TEXT = Base64.getUrlEncoder().withoutPadding();
    private static final Duration COOLDOWN = Duration.ofMinutes(5);
    private static final Duration CAP_WINDOW = Duration.ofHours(1);
    private static final int HOURLY_CAP = 5;
    // One atomic statement replaces the earlier token only outside the cooldown and under the hourly cap
    private static final String ISSUE = """
            INSERT INTO account_tokens
                (id, user_id, purpose, token_hash, issued_at, expires_at, window_started_at, issued_count)
            VALUES (:id, :userId, :purpose, :tokenHash, :now, :expiresAt, :now, 1)
            ON CONFLICT (user_id, purpose) DO UPDATE SET
                id = EXCLUDED.id,
                token_hash = EXCLUDED.token_hash,
                issued_at = EXCLUDED.issued_at,
                expires_at = EXCLUDED.expires_at,
                used_at = NULL,
                window_started_at = CASE WHEN account_tokens.window_started_at <= :windowStart THEN :now
                                         ELSE account_tokens.window_started_at END,
                issued_count = CASE WHEN account_tokens.window_started_at <= :windowStart THEN 1
                                    ELSE account_tokens.issued_count + 1 END
            WHERE account_tokens.issued_at <= :cooldownStart
                AND (account_tokens.window_started_at <= :windowStart OR account_tokens.issued_count < :hourlyCap)
            RETURNING id
            """;
    // One conditional statement, so a token is consumed at most once even under a race
    private static final String CONSUME = """
            UPDATE account_tokens SET used_at = :now
            WHERE token_hash = :tokenHash AND purpose = :purpose AND used_at IS NULL AND expires_at > :now
            RETURNING user_id
            """;
    private static final String FIND = """
            SELECT user_id FROM account_tokens
            WHERE token_hash = :tokenHash AND purpose = :purpose AND used_at IS NULL AND expires_at > :now
            """;
    // Keeps every row, so the cooldown and hourly cap counters survive
    private static final String VOID_ALL =
            "UPDATE account_tokens SET used_at = :now WHERE user_id = :userId AND used_at IS NULL";
    // A row stays until its token and its cap window have both passed, so the purge never resets the hourly counters
    private static final String DELETE_EXPIRED =
            "DELETE FROM account_tokens WHERE expires_at <= :now AND window_started_at <= :windowStart";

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

    /** A fresh raw token with its SHA-256 hash. */
    public record MintedToken(String token, String tokenHash) {
    }

    /** Makes a token and its hash, the work every token request does even when it emails no one. */
    public MintedToken mint() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = TOKEN_TEXT.encodeToString(bytes);
        return new MintedToken(token, hash(token));
    }

    /** Replaces the user's earlier token of this purpose, or returns empty inside the cooldown or over the cap. */
    public Optional<IssuedToken> issue(UUID userId, TokenPurpose purpose) {
        MintedToken minted = mint();
        IssuedToken issued = new IssuedToken(UUID.randomUUID(), minted.token());
        Instant now = clock.instant();
        return jdbc.sql(ISSUE)
                .param("id", issued.id())
                .param("userId", userId)
                .param("purpose", purpose.name())
                .param("tokenHash", minted.tokenHash())
                .param("now", utc(now))
                .param("expiresAt", utc(now.plus(purpose.lifetime())))
                .param("cooldownStart", utc(now.minus(COOLDOWN)))
                .param("windowStart", utc(now.minus(CAP_WINDOW)))
                .param("hourlyCap", HOURLY_CAP)
                .query(UUID.class)
                .optional()
                .map(id -> issued);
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

    /** Returns the user of an unused, unexpired token without using it. */
    public Optional<UUID> find(String token, TokenPurpose purpose) {
        return jdbc.sql(FIND)
                .param("now", utc(clock.instant()))
                .param("tokenHash", hash(token))
                .param("purpose", purpose.name())
                .query(UUID.class)
                .optional();
    }

    /** Stops every outstanding token of the user from working. */
    public void voidAll(UUID userId) {
        jdbc.sql(VOID_ALL).param("now", utc(clock.instant())).param("userId", userId).update();
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    public void deleteExpired() {
        Instant now = clock.instant();
        jdbc.sql(DELETE_EXPIRED)
                .param("now", utc(now))
                .param("windowStart", utc(now.minus(CAP_WINDOW)))
                .update();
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
