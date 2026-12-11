CREATE TABLE notification_log (
    id uuid PRIMARY KEY,
    -- A row's source is a registration or, for an account email, an account token
    source_id uuid NOT NULL,
    event_id uuid,
    recipient_email varchar(320) NOT NULL,
    notification_type varchar(60) NOT NULL,
    status varchar(30) NOT NULL,
    -- The log keeps the subject only, so no email body outlives the send
    rendered_subject varchar(240),
    created_at timestamptz NOT NULL,
    CONSTRAINT uk_notification_source_type UNIQUE (source_id, notification_type),
    CONSTRAINT ck_notification_log_type CHECK (notification_type IN
        ('REGISTRATION_CONFIRMED', 'REGISTRATION_CANCELLED', 'EVENT_CANCELLED', 'CHECK_IN_CONFIRMATION',
         'ACCOUNT_VERIFICATION', 'PASSWORD_RESET')),
    CONSTRAINT ck_notification_log_status CHECK (status IN ('SENT', 'FAILED', 'REJECTED')),
    -- Only an account email has no event
    CONSTRAINT ck_notification_log_event_id
        CHECK ((event_id IS NULL) = (notification_type IN ('ACCOUNT_VERIFICATION', 'PASSWORD_RESET')))
);
