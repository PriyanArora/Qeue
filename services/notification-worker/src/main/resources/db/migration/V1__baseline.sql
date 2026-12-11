CREATE TABLE notification_log (
    id uuid PRIMARY KEY,
    registration_id uuid NOT NULL,
    event_id uuid NOT NULL,
    recipient_email varchar(320) NOT NULL,
    notification_type varchar(60) NOT NULL,
    status varchar(30) NOT NULL,
    rendered_subject varchar(240),
    rendered_body text,
    created_at timestamptz NOT NULL,
    CONSTRAINT uk_notification_registration_type UNIQUE (registration_id, notification_type),
    CONSTRAINT ck_notification_log_type CHECK (notification_type IN
        ('REGISTRATION_CONFIRMED', 'REGISTRATION_CANCELLED', 'EVENT_CANCELLED', 'CHECK_IN_CONFIRMATION')),
    CONSTRAINT ck_notification_log_status CHECK (status IN ('SENT', 'FAILED', 'REJECTED'))
);
