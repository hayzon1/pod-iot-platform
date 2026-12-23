package com.pod.iot;

import com.pod.iot.config.AppProperties;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

/** Fixed clock and settings for unit tests. */
public final class TestSettings {

    public static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");
    public static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private TestSettings() {
    }

    public static AppProperties properties() {
        return new AppProperties(
                new AppProperties.Jwt("x".repeat(32), "test", Duration.ofHours(1)),
                new AppProperties.Auth(true, "", ""),
                new AppProperties.Status(Duration.ofMinutes(5), Duration.ofMinutes(15)),
                new AppProperties.Telemetry(3, Duration.ofMinutes(5), Duration.ofDays(30)),
                new AppProperties.RateLimit(10, 10));
    }
}
