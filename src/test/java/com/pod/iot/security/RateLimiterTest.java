package com.pod.iot.security;

import com.pod.iot.TestSettings;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

    @Test
    void blocksOnlyTheCallerThatIsOverItsLimit() {
        RateLimiter limiter = new RateLimiter(TestSettings.CLOCK);

        assertThat(limiter.tryAcquire("a", 2)).isTrue();
        assertThat(limiter.tryAcquire("a", 2)).isTrue();
        assertThat(limiter.tryAcquire("a", 2)).isFalse();
        assertThat(limiter.tryAcquire("b", 2)).isTrue();
    }
}
