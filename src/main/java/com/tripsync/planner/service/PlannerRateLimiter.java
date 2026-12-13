package com.tripsync.planner.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each AI plan costs real LLM and API calls, so each user gets a limited number per hour.
 * In-memory sliding window: good enough for a single instance.
 */
@Component
public class PlannerRateLimiter {
    private static final Duration WINDOW = Duration.ofHours(1);

    private final int maxPerHour;
    private final Clock clock;
    private final Map<Long, Deque<Instant>> calls = new ConcurrentHashMap<>();

    @Autowired
    public PlannerRateLimiter(@Value("${app.planner.max-requests-per-hour:10}") int maxPerHour) {
        this(maxPerHour, Clock.systemUTC());
    }

    PlannerRateLimiter(int maxPerHour, Clock clock) {
        this.maxPerHour = maxPerHour;
        this.clock = clock;
    }

    public void acquire(Long userId) {
        if (maxPerHour <= 0) {
            return;
        }
        Instant now = clock.instant();
        Deque<Instant> window = calls.computeIfAbsent(userId, id -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && window.peekFirst().isBefore(now.minus(WINDOW))) {
                window.pollFirst();
            }
            if (window.size() >= maxPerHour) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "You have used all " + maxPerHour + " AI plans for this hour. Please try again later.");
            }
            window.addLast(now);
        }
    }
}
