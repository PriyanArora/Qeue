-- Nothing reads the message id or queries by created_at or recipient.
ALTER TABLE notification_log DROP COLUMN message_id;
DROP INDEX idx_notification_log_created_at;
DROP INDEX idx_notification_log_recipient;
