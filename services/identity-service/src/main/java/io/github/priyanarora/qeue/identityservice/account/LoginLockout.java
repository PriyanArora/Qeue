package io.github.priyanarora.qeue.identityservice.account;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;

/** Counts failed logins per normalised email and locks it after too many in one window. */
@Component
public class LoginLockout {
    private static final int MAX_FAILURES = 10;
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final Duration LOCK = Duration.ofMinutes(15);
    // One atomic statement, and a locked row is left alone so the lock never grows
    private static final String RECORD_FAILURE = """
            INSERT INTO login_failures (email, failed_count, window_started_at, locked_until)
            VALUES (:email, 1, :now, NULL)
            ON CONFLICT (email) DO UPDATE SET
                failed_count = CASE WHEN login_failures.window_started_at <= :windowStart THEN 1
                                    ELSE login_failures.failed_count + 1 END,
                window_started_at = CASE WHEN login_failures.window_started_at <= :windowStart THEN :now
                                         ELSE login_failures.window_started_at END,
                locked_until = CASE WHEN login_failures.window_started_at > :windowStart
                                         AND login_failures.failed_count + 1 >= :maxFailures THEN :lockedUntil END
            WHERE login_failures.locked_until IS NULL OR login_failures.locked_until <= :now
            RETURNING locked_until IS NOT NULL
            """;
    private static final String IS_LOCKED =
            "SELECT EXISTS (SELECT 1 FROM login_failures WHERE email = :email AND locked_until > :now)";
    private static final String CLEAR = "DELETE FROM login_failures WHERE email = :email";
    private static final String DELETE_EXPIRED = """
            DELETE FROM login_failures
            WHERE window_started_at <= :windowStart AND (locked_until IS NULL OR locked_until <= :now)
            """;

    private final JdbcClient jdbc;
    private final Clock clock;

    public LoginLockout(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public boolean isLocked(String email) {
        return jdbc.sql(IS_LOCKED)
                .param("email", email)
                .param("now", utc(clock.instant()))
                .query(Boolean.class)
                .single();
    }

    /** Counts one failure and returns true only when this failure locks the email. */
    public boolean recordFailure(String email) {
        Instant now = clock.instant();
        return jdbc.sql(RECORD_FAILURE)
                .param("email", email)
                .param("now", utc(now))
                .param("windowStart", utc(now.minus(WINDOW)))
                .param("maxFailures", MAX_FAILURES)
                .param("lockedUntil", utc(now.plus(LOCK)))
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }

    public void clear(String email) {
        jdbc.sql(CLEAR).param("email", email).update();
    }

    /** Deletes rows whose window and lock have both passed. */
    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    public void deleteExpired() {
        Instant now = clock.instant();
        jdbc.sql(DELETE_EXPIRED)
                .param("windowStart", utc(now.minus(WINDOW)))
                .param("now", utc(now))
                .update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
