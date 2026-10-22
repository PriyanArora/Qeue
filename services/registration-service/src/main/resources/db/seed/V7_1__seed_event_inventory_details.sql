UPDATE event_inventory
SET organizer_id = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa1',
    venue_name = title,
    timezone = 'UTC'
WHERE event_id IN (
    '11111111-1111-1111-1111-111111111001',
    '11111111-1111-1111-1111-111111111002',
    '11111111-1111-1111-1111-111111111005'
);

UPDATE event_inventory
SET organizer_id = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa2',
    venue_name = title,
    timezone = 'UTC'
WHERE event_id = '11111111-1111-1111-1111-111111111004';
