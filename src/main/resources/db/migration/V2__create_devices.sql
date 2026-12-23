-- id is internal and used for joins. external_id is the public deviceId, e.g. POD-LOOP-001.
CREATE TABLE devices (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    external_id  VARCHAR(64)  NOT NULL,
    name         VARCHAR(120) NOT NULL,
    site         VARCHAR(120) NOT NULL,
    location     VARCHAR(200),
    metadata     JSONB        NOT NULL DEFAULT '{}'::jsonb,
    api_key_hash CHAR(64)     NOT NULL,
    last_seen_at TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_devices_external_id UNIQUE (external_id),
    CONSTRAINT uq_devices_api_key_hash UNIQUE (api_key_hash)
);

CREATE INDEX ix_devices_site ON devices (site);
CREATE INDEX ix_devices_last_seen_at ON devices (last_seen_at);
