package com.tripsync.planner.service;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlannerRateLimiterTest {

    static class MutableClock extends Clock {
        Instant now = Instant.parse("2027-01-01T10:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void limitsPerUserPerHour() {
        MutableClock clock = new MutableClock();
        PlannerRateLimiter limiter = new PlannerRateLimiter(2, clock);
        limiter.acquire(1L);
        limiter.acquire(1L);
        assertThatThrownBy(() -> limiter.acquire(1L)).isInstanceOf(ResponseStatusException.class);
        assertThatCode(() -> limiter.acquire(2L)).doesNotThrowAnyException();
        clock.now = clock.now.plus(Duration.ofMinutes(61));
        assertThatCode(() -> limiter.acquire(1L)).doesNotThrowAnyException();
    }
}
