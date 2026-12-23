package com.pod.iot.alert;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Looks for silent devices on a schedule. The first run waits for a grace period: if the API itself was down,
 * devices need a moment to report again before they are called offline.
 */
@Component
@ConditionalOnProperty("app.monitor.enabled")
class OfflineMonitor {

    private final AlertService alertService;

    OfflineMonitor(AlertService alertService) {
        this.alertService = alertService;
    }

    @Scheduled(initialDelayString = "${app.monitor.startup-grace}", fixedDelayString = "${app.monitor.interval}")
    void run() {
        alertService.openOfflineAlerts();
    }
}
