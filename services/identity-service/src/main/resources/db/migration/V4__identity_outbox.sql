CREATE TABLE identity_outbox_messages (
    id uuid PRIMARY KEY,
    seq bigint GENERATED ALWAYS AS IDENTITY,
    aggregate_id uuid NOT NULL,
    event_type varchar(120) NOT NULL,
    routing_key varchar(120) NOT NULL,
    payload_json text,
    status varchar(30) NOT NULL,
    created_at timestamptz NOT NULL,
    published_at timestamptz,
    request_id varchar(64),
    CONSTRAINT ck_identity_outbox_messages_status CHECK (status IN ('PENDING', 'PUBLISHED')),
    -- A sent row keeps no payload, so tokens never outlive the send
    CONSTRAINT ck_identity_outbox_messages_shape CHECK (
        (status = 'PENDING' AND payload_json IS NOT NULL AND published_at IS NULL)
        OR (status = 'PUBLISHED' AND payload_json IS NULL AND published_at IS NOT NULL)
    )
);

-- The publisher reads pending rows in seq order
CREATE INDEX idx_identity_outbox_pending_seq ON identity_outbox_messages (seq) WHERE status = 'PENDING';

-- The publisher deletes week-old published rows on each run
CREATE INDEX idx_identity_outbox_published_at ON identity_outbox_messages (published_at) WHERE status = 'PUBLISHED';
