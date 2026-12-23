package com.pod.iot.alert;

import com.pod.iot.common.SqlFilter;
import com.pod.iot.common.SqlTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

@Repository
class AlertRepository {

    private static final String FROM = " FROM alerts a JOIN devices d ON d.id = a.device_id";

    private final JdbcClient jdbc;

    AlertRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Threshold> findThresholds() {
        return jdbc.sql("SELECT parameter, min_value, max_value, severity FROM alert_thresholds")
                .query((rs, row) -> new Threshold(rs.getString("parameter"), rs.getBigDecimal("min_value"),
                        rs.getBigDecimal("max_value"), Severity.valueOf(rs.getString("severity"))))
                .list();
    }

    /**
     * Opens an alert, or updates the one already open. The partial unique index uq_alerts_open guarantees
     * there is never a second open alert for the same device and parameter.
     */
    void openOrUpdateBreach(long deviceId, String parameter, Severity severity, String message, BigDecimal value,
                            Instant now) {
        jdbc.sql("""
                        INSERT INTO alerts (device_id, type, parameter, severity, status, message, trigger_value,
                                            opened_at, last_triggered_at)
                        VALUES (:deviceId, 'THRESHOLD_BREACH', :parameter, :severity, 'OPEN', :message, :value, :now, :now)
                        ON CONFLICT (device_id, type, COALESCE(parameter, '')) WHERE status = 'OPEN'
                        DO UPDATE SET occurrences = alerts.occurrences + 1,
                                      last_triggered_at = EXCLUDED.last_triggered_at,
                                      trigger_value = EXCLUDED.trigger_value,
                                      message = EXCLUDED.message
                        """)
                .param("deviceId", deviceId)
                .param("parameter", parameter)
                .param("severity", severity.name())
                .param("message", message)
                .param("value", value)
                .param("now", SqlTime.param(now))
                .update();
    }

    void resolveBreach(long deviceId, String parameter, Instant now) {
        jdbc.sql("""
                        UPDATE alerts SET status = 'RESOLVED', resolved_at = :now
                        WHERE device_id = :deviceId AND type = 'THRESHOLD_BREACH' AND parameter = :parameter
                          AND status = 'OPEN'
                        """)
                .param("now", SqlTime.param(now))
                .param("deviceId", deviceId)
                .param("parameter", parameter)
                .update();
    }

    /**
     * Opens one alert for each device that has been silent since the cutoff and has none open yet.
     * A device that has never reported is measured from when it was registered.
     * FOR UPDATE makes PostgreSQL check last_seen_at again if telemetry arrived in the meantime, and
     * SKIP LOCKED leaves a device that is reporting right now for the next run.
     */
    int openOfflineAlerts(Instant cutoff, Instant now) {
        return jdbc.sql("""
                        WITH silent AS (
                            SELECT d.id, d.last_seen_at
                            FROM devices d
                            WHERE COALESCE(d.last_seen_at, d.created_at) < :cutoff
                              AND NOT EXISTS (SELECT 1 FROM alerts a
                                              WHERE a.device_id = d.id AND a.type = 'DEVICE_OFFLINE'
                                                AND a.status = 'OPEN')
                            FOR UPDATE OF d SKIP LOCKED
                        )
                        INSERT INTO alerts (device_id, type, severity, status, message, opened_at, last_triggered_at)
                        SELECT id, 'DEVICE_OFFLINE', 'CRITICAL', 'OPEN',
                               CASE WHEN last_seen_at IS NULL THEN 'Device has never reported'
                                    ELSE 'Device has stopped reporting' END,
                               :now, :now
                        FROM silent
                        ON CONFLICT (device_id, type, COALESCE(parameter, '')) WHERE status = 'OPEN' DO NOTHING
                        """)
                .param("cutoff", SqlTime.param(cutoff))
                .param("now", SqlTime.param(now))
                .update();
    }

    void resolveOffline(long deviceId, Instant now) {
        jdbc.sql("""
                        UPDATE alerts SET status = 'RESOLVED', resolved_at = :now
                        WHERE device_id = :deviceId AND type = 'DEVICE_OFFLINE' AND status = 'OPEN'
                        """)
                .param("now", SqlTime.param(now))
                .param("deviceId", deviceId)
                .update();
    }

    List<AlertResponse> find(SqlFilter filter, int page, int size) {
        return jdbc.sql("SELECT a.*, d.external_id" + FROM + filter.where()
                        + " ORDER BY a.opened_at DESC, a.id DESC LIMIT :limit OFFSET :offset")
                .params(filter.pageParams(page, size))
                .query(AlertRepository::map)
                .list();
    }

    long count(SqlFilter filter) {
        return jdbc.sql("SELECT COUNT(*)" + FROM + filter.where())
                .params(filter.params())
                .query(Long.class)
                .single();
    }

    private static AlertResponse map(ResultSet rs, int row) throws SQLException {
        BigDecimal value = rs.getBigDecimal("trigger_value");
        return new AlertResponse(rs.getLong("id"), rs.getString("external_id"),
                AlertType.valueOf(rs.getString("type")), rs.getString("parameter"),
                Severity.valueOf(rs.getString("severity")), AlertStatus.valueOf(rs.getString("status")),
                rs.getString("message"), value == null ? null : value.stripTrailingZeros(), rs.getInt("occurrences"),
                SqlTime.read(rs, "opened_at"), SqlTime.read(rs, "last_triggered_at"), SqlTime.read(rs, "resolved_at"));
    }
}
