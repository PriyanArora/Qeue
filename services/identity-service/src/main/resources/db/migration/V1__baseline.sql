CREATE TABLE identity_users (
    id uuid PRIMARY KEY,
    email varchar(320) NOT NULL,
    password_hash varchar(255) NOT NULL,
    display_name varchar(120) NOT NULL,
    role varchar(30) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    -- Null until the owner proves the email
    email_verified_at timestamptz,
    CONSTRAINT uk_identity_users_email UNIQUE (email),
    CONSTRAINT ck_identity_users_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_identity_users_role CHECK (role IN ('ATTENDEE', 'ORGANIZER')),
    -- Every hash names its algorithm, so a later algorithm can sit beside BCrypt
    CONSTRAINT ck_identity_users_password_hash_prefixed CHECK (password_hash LIKE '{%}%')
);

-- One row per normalised email with recent failed logins, known or not
CREATE TABLE login_failures (
    email varchar(320) PRIMARY KEY,
    failed_count integer NOT NULL CHECK (failed_count > 0),
    window_started_at timestamptz NOT NULL,
    locked_until timestamptz,
    CONSTRAINT ck_login_failures_email_lower CHECK (email = lower(email))
);

CREATE TABLE identity_outbox_messages (
    id uuid PRIMARY KEY,
    seq bigint GENERATED ALWAYS AS IDENTITY,
    aggregate_id uuid NOT NULL,
    event_type varchar(120) NOT NULL,
    routing_key varchar(120) NOT NULL,
    payload_json text,
    status varchar(30) NOT NULL,
    created_at timestamptz NOT NULL,
    published_at timestamptz,
    request_id varchar(64),
    CONSTRAINT ck_identity_outbox_messages_status CHECK (status IN ('PENDING', 'PUBLISHED')),
    -- A sent row keeps no payload, so tokens never outlive the send
    CONSTRAINT ck_identity_outbox_messages_shape CHECK (
        (status = 'PENDING' AND payload_json IS NOT NULL AND published_at IS NULL)
        OR (status = 'PUBLISHED' AND payload_json IS NULL AND published_at IS NOT NULL)
    )
);

-- The publisher reads pending rows in seq order
CREATE INDEX idx_identity_outbox_pending_seq ON identity_outbox_messages (seq) WHERE status = 'PENDING';

-- The publisher deletes week-old published rows on each run
CREATE INDEX idx_identity_outbox_published_at ON identity_outbox_messages (published_at) WHERE status = 'PUBLISHED';

-- One live single-use token per account and purpose, stored only as its SHA-256 hex
-- The window columns count the tokens issued in the current 24-hour window for the daily cap
CREATE TABLE account_tokens (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES identity_users (id) ON DELETE CASCADE,
    purpose varchar(30) NOT NULL,
    token_hash char(64) NOT NULL,
    issued_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at timestamptz,
    window_started_at timestamptz NOT NULL,
    issued_count integer NOT NULL,
    CONSTRAINT uk_account_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT uk_account_tokens_user_purpose UNIQUE (user_id, purpose),
    CONSTRAINT ck_account_tokens_purpose CHECK (purpose IN ('VERIFY_EMAIL', 'RESET_PASSWORD'))
);
