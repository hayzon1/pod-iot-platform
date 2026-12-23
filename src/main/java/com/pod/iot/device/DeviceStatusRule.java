package com.pod.iot.device;

import com.pod.iot.config.AppProperties;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Status is worked out from last_seen_at when it is needed and never stored, so it cannot go out of date.
 * With the default settings: seen within 5 minutes is ONLINE, within 15 minutes is STALE, otherwise OFFLINE.
 * A device that has never reported is OFFLINE.
 */
@Component
public class DeviceStatusRule {

    private final Duration onlineWithin;
    private final Duration offlineAfter;
    private final Clock clock;

    public DeviceStatusRule(AppProperties properties, Clock clock) {
        this.onlineWithin = properties.status().onlineWithin();
        this.offlineAfter = properties.status().offlineAfter();
        this.clock = clock;
        if (onlineWithin.compareTo(offlineAfter) >= 0) {
            throw new IllegalStateException("ONLINE_WITHIN must be shorter than OFFLINE_AFTER");
        }
    }

    public DeviceStatus of(Instant lastSeenAt) {
        if (lastSeenAt == null || lastSeenAt.isBefore(offlineCutoff())) {
            return DeviceStatus.OFFLINE;
        }
        return lastSeenAt.isBefore(onlineCutoff()) ? DeviceStatus.STALE : DeviceStatus.ONLINE;
    }

    public Instant onlineCutoff() {
        return clock.instant().minus(onlineWithin);
    }

    public Instant offlineCutoff() {
        return clock.instant().minus(offlineAfter);
    }
}
