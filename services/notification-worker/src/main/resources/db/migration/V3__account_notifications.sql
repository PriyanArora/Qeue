-- A row's source is a registration or, for an account email, a verification token
ALTER TABLE notification_log RENAME COLUMN registration_id TO source_id;
ALTER TABLE notification_log RENAME CONSTRAINT uk_notification_registration_type TO uk_notification_source_type;

ALTER TABLE notification_log ALTER COLUMN event_id DROP NOT NULL;

ALTER TABLE notification_log DROP CONSTRAINT ck_notification_log_type;
ALTER TABLE notification_log ADD CONSTRAINT ck_notification_log_type CHECK (notification_type IN
    ('REGISTRATION_CONFIRMED', 'REGISTRATION_CANCELLED', 'EVENT_CANCELLED', 'CHECK_IN_CONFIRMATION',
     'ACCOUNT_VERIFICATION'));

-- Only an account email has no event
ALTER TABLE notification_log ADD CONSTRAINT ck_notification_log_event_id
    CHECK ((event_id IS NULL) = (notification_type = 'ACCOUNT_VERIFICATION'));
