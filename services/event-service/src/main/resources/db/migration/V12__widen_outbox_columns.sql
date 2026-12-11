-- Widens the outbox columns to the sizes the registration outbox uses.
ALTER TABLE event_outbox_messages
    ALTER COLUMN event_type TYPE VARCHAR(120),
    ALTER COLUMN status TYPE VARCHAR(30);
