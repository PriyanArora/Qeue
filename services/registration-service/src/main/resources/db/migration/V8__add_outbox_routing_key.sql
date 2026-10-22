-- Routing key is fixed when the row is written (OUT-3).
ALTER TABLE registration_outbox_messages ADD COLUMN routing_key VARCHAR(120);

UPDATE registration_outbox_messages
SET routing_key = CASE event_type
    WHEN 'RegistrationConfirmed' THEN 'registration.confirmed.v1'
    WHEN 'RegistrationCancelled' THEN 'registration.cancelled.v1'
    WHEN 'CheckInCompleted' THEN 'checkin.completed.v1'
END;

ALTER TABLE registration_outbox_messages ALTER COLUMN routing_key SET NOT NULL;
