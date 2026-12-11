CREATE TABLE identity_users (
    id uuid PRIMARY KEY,
    email varchar(320) NOT NULL,
    password_hash varchar(255) NOT NULL,
    display_name varchar(120) NOT NULL,
    role varchar(30) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT uk_identity_users_email UNIQUE (email),
    CONSTRAINT ck_identity_users_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_identity_users_role CHECK (role IN ('ATTENDEE', 'ORGANIZER'))
);
