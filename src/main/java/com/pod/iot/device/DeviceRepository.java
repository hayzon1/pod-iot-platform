package com.pod.iot.device;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pod.iot.common.SqlFilter;
import com.pod.iot.common.SqlTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class DeviceRepository {

    private static final String COLUMNS = "id, external_id, name, site, location, metadata, last_seen_at, created_at";
    private static final TypeReference<Map<String, Object>> JSON_MAP = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    DeviceRepository(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    /** Empty when the deviceId is already taken. The unique constraint decides, so two requests cannot both win. */
    Optional<Device> insertIfAbsent(String externalId, String name, String site, String location,
                                    Map<String, Object> metadata, String apiKeyHash) {
        return jdbc.sql("""
                        INSERT INTO devices (external_id, name, site, location, metadata, api_key_hash)
                        VALUES (:externalId, :name, :site, :location, CAST(:metadata AS jsonb), :apiKeyHash)
                        ON CONFLICT (external_id) DO NOTHING
                        RETURNING id, external_id, name, site, location, metadata, last_seen_at, created_at
                        """)
                .param("externalId", externalId)
                .param("name", name)
                .param("site", site)
                .param("location", location)
                .param("metadata", toJson(metadata))
                .param("apiKeyHash", apiKeyHash)
                .query(this::map)
                .optional();
    }

    public Optional<Device> findByExternalId(String externalId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM devices WHERE external_id = :externalId")
                .param("externalId", externalId)
                .query(this::map)
                .optional();
    }

    public Optional<DevicePrincipal> findByApiKeyHash(String apiKeyHash) {
        return jdbc.sql("SELECT id, external_id FROM devices WHERE api_key_hash = :apiKeyHash")
                .param("apiKeyHash", apiKeyHash)
                .query((rs, row) -> new DevicePrincipal(rs.getLong("id"), rs.getString("external_id")))
                .optional();
    }

    boolean replaceApiKeyHash(String externalId, String apiKeyHash) {
        return jdbc.sql("UPDATE devices SET api_key_hash = :apiKeyHash WHERE external_id = :externalId")
                .param("apiKeyHash", apiKeyHash)
                .param("externalId", externalId)
                .update() == 1;
    }

    /** Also locks the device row, so batches from one device are processed one at a time. */
    public void markSeen(long id, Instant now) {
        jdbc.sql("UPDATE devices SET last_seen_at = GREATEST(last_seen_at, :now) WHERE id = :id")
                .param("now", SqlTime.param(now))
                .param("id", id)
                .update();
    }

    List<Device> find(SqlFilter filter, int page, int size) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM devices" + filter.where()
                        + " ORDER BY external_id LIMIT :limit OFFSET :offset")
                .params(filter.pageParams(page, size))
                .query(this::map)
                .list();
    }

    long count(SqlFilter filter) {
        return jdbc.sql("SELECT COUNT(*) FROM devices" + filter.where())
                .params(filter.params())
                .query(Long.class)
                .single();
    }

    private Device map(ResultSet rs, int row) throws SQLException {
        return new Device(rs.getLong("id"), rs.getString("external_id"), rs.getString("name"), rs.getString("site"),
                rs.getString("location"), fromJson(rs.getString("metadata")),
                SqlTime.read(rs, "last_seen_at"), SqlTime.read(rs, "created_at"));
    }

    private String toJson(Map<String, Object> metadata) {
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write device metadata", e);
        }
    }

    private Map<String, Object> fromJson(String json) {
        try {
            return objectMapper.readValue(json, JSON_MAP);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read device metadata", e);
        }
    }
}
