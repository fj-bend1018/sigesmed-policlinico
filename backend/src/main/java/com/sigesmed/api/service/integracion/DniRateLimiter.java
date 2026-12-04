package com.sigesmed.api.service.integracion;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class DniRateLimiter {
    private static final int DEFAULT_MAX_REQUESTS = 10;
    private static final Duration DEFAULT_WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final int maxRequests;
    private final Duration window;
    private final Map<String, Deque<Instant>> requestsByIp = new ConcurrentHashMap<>();

    @Autowired
    public DniRateLimiter(Clock clock) {
        this(clock, DEFAULT_MAX_REQUESTS, DEFAULT_WINDOW);
    }

    public DniRateLimiter(Clock clock, int maxRequests, Duration window) {
        this.clock = clock;
        this.maxRequests = maxRequests;
        this.window = window;
    }

    public boolean allow(String clientIp) {
        String key = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
        Instant now = Instant.now(clock);
        Instant cutoff = now.minus(window);
        Deque<Instant> timestamps = requestsByIp.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }

    public void reset() {
        requestsByIp.clear();
    }
}
