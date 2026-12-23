-- Demo devices for a local dashboard. Safe to run again.
-- Their keys are random and unknown. Use POST /api/v1/devices/{deviceId}/api-key to get a usable one.
INSERT INTO devices (external_id, name, site, location, metadata, api_key_hash, last_seen_at, created_at)
VALUES
    ('DEMO-LOOP-001', 'Demo loop, reporting', 'Demo Site A', 'Tank 1', '{"model": "loop-v2"}',
     encode(sha256(gen_random_uuid()::text::bytea), 'hex'), now(), now() - interval '7 days'),
    ('DEMO-LOOP-002', 'Demo loop, stale', 'Demo Site A', 'Tank 2', '{"model": "loop-v2"}',
     encode(sha256(gen_random_uuid()::text::bytea), 'hex'), now() - interval '10 minutes', now() - interval '7 days'),
    ('DEMO-LOOP-003', 'Demo loop, offline', 'Demo Site B', 'Tank 1', '{"model": "loop-v1"}',
     encode(sha256(gen_random_uuid()::text::bytea), 'hex'), now() - interval '1 day', now() - interval '7 days')
ON CONFLICT (external_id) DO NOTHING;

INSERT INTO readings (device_id, parameter, value, unit, recorded_at, received_at)
SELECT d.id, p.parameter, p.base + (n % 5) * 0.1, p.unit, t.at, t.at
FROM devices d
CROSS JOIN (VALUES ('ph', 7.0, 'pH'), ('temperature', 27.5, '°C')) AS p (parameter, base, unit)
CROSS JOIN generate_series(0, 23) AS n
CROSS JOIN LATERAL (SELECT d.last_seen_at - n * interval '5 minutes' AS at) t
WHERE d.external_id LIKE 'DEMO-LOOP-%'
ON CONFLICT (device_id, parameter, recorded_at) DO NOTHING;
