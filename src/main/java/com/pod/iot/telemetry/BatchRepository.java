package com.pod.iot.telemetry;

import com.pod.iot.common.SqlTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;

/** Remembers which Idempotency-Keys a device has used and what the answer was. */
@Repository
class BatchRepository {

    record StoredBatch(String payloadHash, int accepted, int duplicates) {
    }

    private final JdbcClient jdbc;

    BatchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns false when the key was used before. */
    boolean claim(long deviceId, String idempotencyKey, String payloadHash, Instant now) {
        return jdbc.sql("""
                        INSERT INTO telemetry_batches (device_id, idempotency_key, payload_hash, created_at)
                        VALUES (:deviceId, :idempotencyKey, :payloadHash, :now)
                        ON CONFLICT (device_id, idempotency_key) DO NOTHING
                        """)
                .param("deviceId", deviceId)
                .param("idempotencyKey", idempotencyKey)
                .param("payloadHash", payloadHash)
                .param("now", SqlTime.param(now))
                .update() == 1;
    }

    StoredBatch get(long deviceId, String idempotencyKey) {
        return jdbc.sql("""
                        SELECT payload_hash, accepted, duplicates FROM telemetry_batches
                        WHERE device_id = :deviceId AND idempotency_key = :idempotencyKey
                        """)
                .param("deviceId", deviceId)
                .param("idempotencyKey", idempotencyKey)
                .query((rs, row) -> new StoredBatch(
                        rs.getString("payload_hash"), rs.getInt("accepted"), rs.getInt("duplicates")))
                .single();
    }

    void saveResult(long deviceId, String idempotencyKey, int accepted, int duplicates) {
        jdbc.sql("""
                        UPDATE telemetry_batches SET accepted = :accepted, duplicates = :duplicates
                        WHERE device_id = :deviceId AND idempotency_key = :idempotencyKey
                        """)
                .param("accepted", accepted)
                .param("duplicates", duplicates)
                .param("deviceId", deviceId)
                .param("idempotencyKey", idempotencyKey)
                .update();
    }
}
