-- Null until the owner proves the email
ALTER TABLE identity_users ADD COLUMN email_verified_at timestamptz;

-- Accounts made before verification existed keep signing in
UPDATE identity_users SET email_verified_at = created_at;

-- One live single-use token per account and purpose, stored only as its SHA-256 hex
CREATE TABLE account_tokens (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES identity_users (id) ON DELETE CASCADE,
    purpose varchar(30) NOT NULL,
    token_hash char(64) NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at timestamptz,
    CONSTRAINT uk_account_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT uk_account_tokens_user_purpose UNIQUE (user_id, purpose),
    CONSTRAINT ck_account_tokens_purpose CHECK (purpose IN ('VERIFY_EMAIL'))
);
