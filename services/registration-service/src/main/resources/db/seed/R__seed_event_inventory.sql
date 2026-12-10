-- Local-only demo inventory; ids and dates match event-service's R__seed_events.sql.
INSERT INTO event_inventory (
    event_id,
    title,
    starts_at,
    capacity,
    confirmed_count,
    event_status,
    version,
    organizer_id,
    venue_name,
    timezone
) VALUES
(
    '11111111-1111-1111-1111-111111111001',
    'Springfield Java Meetup',
    (date_trunc('day', now() AT TIME ZONE 'UTC') + interval '30 days 18 hours'),
    80,
    0,
    'PUBLISHED',
    0,
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1',
    'Springfield Community Hall',
    'UTC'
),
(
    '11111111-1111-1111-1111-111111111002',
    'Capital City DevOps Workshop',
    (date_trunc('day', now() AT TIME ZONE 'UTC') + interval '45 days 14 hours'),
    40,
    0,
    'PUBLISHED',
    0,
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1',
    'Capital City Library',
    'UTC'
),
(
    '11111111-1111-1111-1111-111111111004',
    'Cancelled Product Demo Day',
    (date_trunc('day', now() AT TIME ZONE 'UTC') + interval '75 days 13 hours'),
    60,
    0,
    'CANCELLED',
    0,
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2',
    'Shelbyville Arts Center',
    'UTC'
),
(
    '11111111-1111-1111-1111-111111111005',
    'Sold Out Capacity Lab',
    (date_trunc('day', now() AT TIME ZONE 'UTC') + interval '50 days 17 hours'),
    1,
    1,
    'PUBLISHED',
    0,
    'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1',
    'Capacity Lab',
    'UTC'
)
ON CONFLICT (event_id) DO NOTHING;
