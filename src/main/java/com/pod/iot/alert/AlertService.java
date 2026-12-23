package com.pod.iot.alert;

import com.pod.iot.common.PageResponse;
import com.pod.iot.common.SqlFilter;
import com.pod.iot.device.DeviceStatusRule;
import com.pod.iot.reading.Reading;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AlertRepository alerts;
    private final DeviceStatusRule statusRule;
    private final Clock clock;

    AlertService(AlertRepository alerts, DeviceStatusRule statusRule, Clock clock) {
        this.alerts = alerts;
        this.statusRule = statusRule;
        this.clock = clock;
    }

    /**
     * Opens, updates or resolves threshold alerts. Readings must be in time order, so a batch that
     * spikes and then recovers leaves a resolved alert behind as evidence.
     */
    public void evaluate(long deviceId, List<Reading> readings, Instant now) {
        if (readings.isEmpty()) {
            return;
        }
        Map<String, Threshold> thresholds = alerts.findThresholds().stream()
                .collect(Collectors.toMap(Threshold::parameter, Function.identity()));
        for (Reading reading : readings) {
            String parameter = reading.parameter().code();
            Threshold threshold = thresholds.get(parameter);
            if (threshold == null) {
                continue;
            }
            if (threshold.isBreachedBy(reading.value())) {
                alerts.openOrUpdateBreach(deviceId, parameter, threshold.severity(),
                        threshold.describe(reading.value(), reading.parameter().unit()), reading.value(), now);
            } else {
                alerts.resolveBreach(deviceId, parameter, now);
            }
        }
    }

    public void deviceReported(long deviceId, Instant now) {
        alerts.resolveOffline(deviceId, now);
    }

    public int openOfflineAlerts() {
        int opened = alerts.openOfflineAlerts(statusRule.offlineCutoff(), clock.instant());
        if (opened > 0) {
            log.warn("Offline alerts opened: {}", opened);
        }
        return opened;
    }

    PageResponse<AlertResponse> list(AlertStatus status, Severity severity, AlertType type, String deviceId,
                                     int page, int size) {
        SqlFilter filter = new SqlFilter()
                .andIfPresent("a.status = :status", "status", name(status))
                .andIfPresent("a.severity = :severity", "severity", name(severity))
                .andIfPresent("a.type = :type", "type", name(type))
                .andIfPresent("d.external_id = :externalId", "externalId", deviceId);
        return PageResponse.of(alerts.find(filter, page, size), page, size, alerts.count(filter));
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }
}
