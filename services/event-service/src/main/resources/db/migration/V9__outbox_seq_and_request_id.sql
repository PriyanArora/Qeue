-- Publishing order is a sequence, never created_at: two rows can share a timestamp (OUT-4). Existing rows are numbered by created_at.
ALTER TABLE event_outbox_messages ADD COLUMN seq BIGSERIAL;

UPDATE event_outbox_messages
SET seq = ranked.n
FROM (SELECT id, row_number() OVER (ORDER BY created_at, id) AS n FROM event_outbox_messages) ranked
WHERE event_outbox_messages.id = ranked.id;

DROP INDEX idx_event_outbox_status_created_at;
CREATE INDEX idx_event_outbox_status_seq ON event_outbox_messages (status, seq);

-- The request that wrote the row; sent as the X-Request-ID message header (OUT-7).
ALTER TABLE event_outbox_messages ADD COLUMN request_id VARCHAR(64);
