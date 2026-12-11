-- A password reset email is an account email too, with no event
ALTER TABLE notification_log DROP CONSTRAINT ck_notification_log_type;
ALTER TABLE notification_log ADD CONSTRAINT ck_notification_log_type CHECK (notification_type IN
    ('REGISTRATION_CONFIRMED', 'REGISTRATION_CANCELLED', 'EVENT_CANCELLED', 'CHECK_IN_CONFIRMATION',
     'ACCOUNT_VERIFICATION', 'PASSWORD_RESET'));

ALTER TABLE notification_log DROP CONSTRAINT ck_notification_log_event_id;
ALTER TABLE notification_log ADD CONSTRAINT ck_notification_log_event_id
    CHECK ((event_id IS NULL) = (notification_type IN ('ACCOUNT_VERIFICATION', 'PASSWORD_RESET')));
