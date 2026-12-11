-- A sent row keeps no payload, so PII and tokens never outlive the send
ALTER TABLE registration_outbox_messages ALTER COLUMN payload_json DROP NOT NULL;

UPDATE registration_outbox_messages
SET payload_json = NULL, published_at = COALESCE(published_at, now())
WHERE status = 'PUBLISHED';

ALTER TABLE registration_outbox_messages ADD CONSTRAINT ck_registration_outbox_messages_shape CHECK (
    (status = 'PENDING' AND payload_json IS NOT NULL AND published_at IS NULL)
    OR (status = 'PUBLISHED' AND payload_json IS NULL AND published_at IS NOT NULL)
);

-- The publisher deletes week-old published rows on each run
CREATE INDEX idx_registration_outbox_published_at ON registration_outbox_messages (published_at) WHERE status = 'PUBLISHED';
