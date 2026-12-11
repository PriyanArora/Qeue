-- Local-only demo inventory with the same ids and dates as the event seed
INSERT INTO event_inventory (
    event_id,
    title,
    starts_at,
    ends_at,
    capacity,
    confirmed_count,
    event_status,
    organizer_id,
    venue_name,
    timezone
) VALUES
(
    '11111111-1111-1111-1111-111111111001',
    'Springfield Java Meetup',
    (date_trunc('day', now(), 'UTC') + interval '30 days 18 hours'),
    (date_trunc('day', now(), 'UTC') + interval '30 days 20 hours'),
    80,
    0,
    'PUBLISHED',
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1',
    'Springfield Community Hall',
    'UTC'
),
(
    '11111111-1111-1111-1111-111111111002',
    'Capital City DevOps Workshop',
    (date_trunc('day', now(), 'UTC') + interval '45 days 14 hours'),
    (date_trunc('day', now(), 'UTC') + interval '45 days 17 hours'),
    40,
    0,
    'PUBLISHED',
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1',
    'Capital City Library',
    'UTC'
),
(
    '11111111-1111-1111-1111-111111111004',
    'Cancelled Product Demo Day',
    (date_trunc('day', now(), 'UTC') + interval '75 days 13 hours'),
    (date_trunc('day', now(), 'UTC') + interval '75 days 16 hours'),
    60,
    0,
    'CANCELLED',
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2',
    'Shelbyville Arts Center',
    'UTC'
),
(
    '11111111-1111-1111-1111-111111111005',
    'Sold Out Capacity Lab',
    (date_trunc('day', now(), 'UTC') + interval '50 days 17 hours'),
    (date_trunc('day', now(), 'UTC') + interval '50 days 18 hours'),
    1,
    1,
    'PUBLISHED',
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1',
    'Capacity Lab',
    'UTC'
)
ON CONFLICT (event_id) DO NOTHING;

-- The sold-out event's only type, full with the one registration below
INSERT INTO registration_type_inventory (
    registration_type_id,
    event_id,
    name,
    capacity,
    confirmed_count,
    active
) VALUES (
    '22222222-2222-2222-2222-222222222005',
    '11111111-1111-1111-1111-111111111005',
    'General admission',
    1,
    1,
    true
)
ON CONFLICT (registration_type_id) DO NOTHING;

-- A guest who cannot log in holds the only seat, and the placeholder hash matches no ticket code
INSERT INTO registrations (
    id,
    event_id,
    attendee_id,
    attendee_email,
    attendee_display_name_snapshot,
    registration_type_id,
    registration_type_name_snapshot,
    status,
    check_in_status,
    ticket_code_hash,
    idempotency_key,
    created_at
) VALUES (
    '33333333-3333-3333-3333-333333333005',
    '11111111-1111-1111-1111-111111111005',
    'cccccccc-cccc-cccc-cccc-ccccccccccc1',
    'guest@qeue.local',
    'Local Guest',
    '22222222-2222-2222-2222-222222222005',
    'General admission',
    'CONFIRMED',
    'NOT_CHECKED_IN',
    'seed-placeholder-not-a-ticket-hash',
    'seed-sold-out-guest',
    now()
)
ON CONFLICT (id) DO NOTHING;
