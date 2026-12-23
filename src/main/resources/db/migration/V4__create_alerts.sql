-- One rule per parameter, applied to every device. A NULL side means no limit.
CREATE TABLE alert_thresholds (
    parameter VARCHAR(40) PRIMARY KEY,
    min_value NUMERIC(18, 6),
    max_value NUMERIC(18, 6),
    severity  VARCHAR(20) NOT NULL CHECK (severity IN ('WARNING', 'CRITICAL')),
    CHECK (min_value IS NOT NULL OR max_value IS NOT NULL),
    CHECK (min_value < max_value)
);

-- Example limits for the assessment. Real limits should come from the operations team.
INSERT INTO alert_thresholds (parameter, min_value, max_value, severity) VALUES
    ('ph',               6.5,  8.5,  'CRITICAL'),
    ('temperature',      10,   35,   'WARNING'),
    ('turbidity',        NULL, 5,    'WARNING'),
    ('dissolved_oxygen', 5,    NULL, 'CRITICAL'),
    ('conductivity',     NULL, 2500, 'WARNING');

CREATE TABLE alerts (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    device_id         BIGINT       NOT NULL REFERENCES devices (id),
    type              VARCHAR(30)  NOT NULL CHECK (type IN ('THRESHOLD_BREACH', 'DEVICE_OFFLINE')),
    parameter         VARCHAR(40),
    severity          VARCHAR(20)  NOT NULL CHECK (severity IN ('WARNING', 'CRITICAL')),
    status            VARCHAR(20)  NOT NULL CHECK (status IN ('OPEN', 'RESOLVED')),
    message           VARCHAR(300) NOT NULL,
    trigger_value     NUMERIC(18, 6),
    occurrences       INTEGER      NOT NULL DEFAULT 1,
    opened_at         TIMESTAMPTZ  NOT NULL,
    last_triggered_at TIMESTAMPTZ  NOT NULL,
    resolved_at       TIMESTAMPTZ,
    CHECK ((type = 'THRESHOLD_BREACH') = (parameter IS NOT NULL)),
    CHECK ((status = 'RESOLVED') = (resolved_at IS NOT NULL))
);

-- At most one OPEN alert per device, type and parameter.
-- COALESCE is needed because NULLs are never equal in a unique index.
CREATE UNIQUE INDEX uq_alerts_open ON alerts (device_id, type, COALESCE(parameter, '')) WHERE status = 'OPEN';

CREATE INDEX ix_alerts_status_opened ON alerts (status, opened_at DESC, id DESC);
