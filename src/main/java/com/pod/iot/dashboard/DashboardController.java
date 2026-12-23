package com.pod.iot.dashboard;

import com.pod.iot.common.SqlTime;
import com.pod.iot.device.DeviceStatusRule;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DashboardController {

    /** online + stale + offline always equals total. alerting counts devices, not alerts, and overlaps the others. */
    record Summary(long total, long online, long stale, long offline, long alerting) {
    }

    private final JdbcClient jdbc;
    private final DeviceStatusRule statusRule;

    DashboardController(JdbcClient jdbc, DeviceStatusRule statusRule) {
        this.jdbc = jdbc;
        this.statusRule = statusRule;
    }

    @GetMapping("/api/v1/dashboard/summary")
    Summary summary() {
        return jdbc.sql("""
                        SELECT COUNT(*) AS total,
                               COUNT(*) FILTER (WHERE last_seen_at >= :online) AS online,
                               COUNT(*) FILTER (WHERE last_seen_at < :online AND last_seen_at >= :offline) AS stale,
                               COUNT(*) FILTER (WHERE last_seen_at IS NULL OR last_seen_at < :offline) AS offline,
                               (SELECT COUNT(DISTINCT device_id) FROM alerts WHERE status = 'OPEN') AS alerting
                        FROM devices
                        """)
                .param("online", SqlTime.param(statusRule.onlineCutoff()))
                .param("offline", SqlTime.param(statusRule.offlineCutoff()))
                .query((rs, row) -> new Summary(rs.getLong("total"), rs.getLong("online"), rs.getLong("stale"),
                        rs.getLong("offline"), rs.getLong("alerting")))
                .single();
    }
}
