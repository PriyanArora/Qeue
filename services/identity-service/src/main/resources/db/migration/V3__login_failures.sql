-- One row per normalised email with recent failed logins, known or not
CREATE TABLE login_failures (
    email varchar(320) PRIMARY KEY,
    failed_count integer NOT NULL CHECK (failed_count > 0),
    window_started_at timestamptz NOT NULL,
    locked_until timestamptz,
    CONSTRAINT ck_login_failures_email_lower CHECK (email = lower(email))
);
