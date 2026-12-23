package com.pod.iot.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts requests per key in one-minute windows, in memory. The limit is therefore per application instance.
 * With several instances this should move to the API gateway or Redis.
 */
@Component
public class RateLimiter {

    private static final int CLEANUP_SIZE = 10_000;

    private record Window(long minute, int count) {
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public RateLimiter(Clock clock) {
        this.clock = clock;
    }

    public boolean tryAcquire(String key, int limitPerMinute) {
        long minute = clock.millis() / 60_000;
        if (windows.size() > CLEANUP_SIZE) {
            windows.values().removeIf(window -> window.minute() < minute);
        }
        Window window = windows.compute(key, (k, current) -> current == null || current.minute() != minute
                ? new Window(minute, 1)
                : new Window(minute, current.count() + 1));
        return window.count() <= limitPerMinute;
    }

    public long secondsUntilNextWindow() {
        return 60 - (clock.millis() / 1000) % 60;
    }
}
