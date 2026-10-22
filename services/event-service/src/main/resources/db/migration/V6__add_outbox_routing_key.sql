ALTER TABLE event_outbox_messages ADD COLUMN routing_key VARCHAR(120);

UPDATE event_outbox_messages
SET routing_key = CASE event_type
    WHEN 'EventPublished' THEN 'event.published.v1'
    WHEN 'EventCancelled' THEN 'event.cancelled.v1'
END;

ALTER TABLE event_outbox_messages ALTER COLUMN routing_key SET NOT NULL;
