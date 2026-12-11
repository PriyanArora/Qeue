-- The log keeps the subject only, so no email body outlives the send
ALTER TABLE notification_log DROP COLUMN rendered_body;
