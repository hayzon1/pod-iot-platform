package com.pod.iot.telemetry;

import com.pod.iot.common.SqlFilter;
import com.pod.iot.common.SqlTime;
import com.pod.iot.reading.Parameter;
import com.pod.iot.reading.Reading;
import com.pod.iot.telemetry.TelemetryDtos.ReadingResponse;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
class ReadingRepository {

    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batchJdbc;

    ReadingRepository(JdbcClient jdbc, NamedParameterJdbcTemplate batchJdbc) {
        this.jdbc = jdbc;
        this.batchJdbc = batchJdbc;
    }

    /** Stores the batch and returns only the readings that were new. The first stored value always wins. */
    List<Reading> insertNew(long deviceId, List<Reading> readings, Instant receivedAt) {
        SqlParameterSource[] rows = readings.stream()
                .map(reading -> new MapSqlParameterSource()
                        .addValue("deviceId", deviceId)
                        .addValue("parameter", reading.parameter().code())
                        .addValue("value", reading.value())
                        .addValue("unit", reading.parameter().unit())
                        .addValue("recordedAt", SqlTime.param(reading.recordedAt()))
                        .addValue("receivedAt", SqlTime.param(receivedAt)))
                .toArray(SqlParameterSource[]::new);
        int[] inserted = batchJdbc.batchUpdate("""
                INSERT INTO readings (device_id, parameter, value, unit, recorded_at, received_at)
                VALUES (:deviceId, :parameter, :value, :unit, :recordedAt, :receivedAt)
                ON CONFLICT (device_id, parameter, recorded_at) DO NOTHING
                """, rows);

        List<Reading> fresh = new ArrayList<>();
        for (int i = 0; i < inserted.length; i++) {
            if (inserted[i] > 0) {
                fresh.add(readings.get(i));
            }
        }
        return fresh;
    }

    Optional<Instant> latestTime(long deviceId, Parameter parameter) {
        return jdbc.sql("""
                        SELECT recorded_at FROM readings
                        WHERE device_id = :deviceId AND parameter = :parameter
                        ORDER BY recorded_at DESC LIMIT 1
                        """)
                .param("deviceId", deviceId)
                .param("parameter", parameter.code())
                .query(OffsetDateTime.class)
                .optional()
                .map(OffsetDateTime::toInstant);
    }

    List<ReadingResponse> find(SqlFilter filter, int page, int size) {
        return jdbc.sql("SELECT parameter, value, unit, recorded_at, received_at FROM readings" + filter.where()
                        + " ORDER BY recorded_at DESC, id DESC LIMIT :limit OFFSET :offset")
                .params(filter.pageParams(page, size))
                .query((rs, row) -> new ReadingResponse(
                        Parameter.fromCode(rs.getString("parameter")).orElseThrow(),
                        rs.getBigDecimal("value").stripTrailingZeros(),
                        rs.getString("unit"),
                        SqlTime.read(rs, "recorded_at"),
                        SqlTime.read(rs, "received_at")))
                .list();
    }

    long count(SqlFilter filter) {
        return jdbc.sql("SELECT COUNT(*) FROM readings" + filter.where())
                .params(filter.params())
                .query(Long.class)
                .single();
    }
}
