package com.pod.iot.device;

import com.pod.iot.TestSettings;
import org.junit.jupiter.api.Test;

import static com.pod.iot.TestSettings.NOW;
import static org.assertj.core.api.Assertions.assertThat;

class DeviceStatusRuleTest {

    private final DeviceStatusRule rule = new DeviceStatusRule(TestSettings.properties(), TestSettings.CLOCK);

    @Test
    void derivesStatusFromLastSeenIncludingTheExactLimits() {
        assertThat(rule.of(NOW)).isEqualTo(DeviceStatus.ONLINE);
        assertThat(rule.of(NOW.minusSeconds(300))).isEqualTo(DeviceStatus.ONLINE);
        assertThat(rule.of(NOW.minusSeconds(301))).isEqualTo(DeviceStatus.STALE);
        assertThat(rule.of(NOW.minusSeconds(900))).isEqualTo(DeviceStatus.STALE);
        assertThat(rule.of(NOW.minusSeconds(901))).isEqualTo(DeviceStatus.OFFLINE);
    }

    @Test
    void deviceThatNeverReportedIsOffline() {
        assertThat(rule.of(null)).isEqualTo(DeviceStatus.OFFLINE);
    }
}
