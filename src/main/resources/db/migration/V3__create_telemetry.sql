CREATE TABLE readings (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    device_id   BIGINT         NOT NULL REFERENCES devices (id),
    parameter   VARCHAR(40)    NOT NULL,
    value       NUMERIC(18, 6) NOT NULL,
    unit        VARCHAR(20)    NOT NULL,
    recorded_at TIMESTAMPTZ    NOT NULL,
    received_at TIMESTAMPTZ    NOT NULL,
    -- Stops the same reading being stored twice, even without an idempotency key.
    -- Its index also serves "one parameter over a time range, newest first".
    CONSTRAINT uq_readings_device_parameter_time UNIQUE (device_id, parameter, recorded_at)
);

-- Serves "all parameters for a device, newest first"
CREATE INDEX ix_readings_device_time ON readings (device_id, recorded_at DESC, id DESC);

-- One row per Idempotency-Key a device has used
CREATE TABLE telemetry_batches (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    device_id       BIGINT       NOT NULL REFERENCES devices (id),
    idempotency_key VARCHAR(100) NOT NULL,
    payload_hash    CHAR(64)     NOT NULL,
    accepted        INTEGER      NOT NULL DEFAULT 0,
    duplicates      INTEGER      NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_batches_device_key UNIQUE (device_id, idempotency_key)
);
