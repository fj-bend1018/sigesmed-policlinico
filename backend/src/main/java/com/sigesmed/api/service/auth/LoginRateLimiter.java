package com.sigesmed.api.service.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Rate limiter por dirección IP para intentos fallidos de inicio de sesión.
 */
@Component
public class LoginRateLimiter {
    private static final int DEFAULT_MAX_FAILURES = 10;
    private static final Duration DEFAULT_WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final int maxFailures;
    private final Duration window;
    private final Map<String, Deque<Instant>> failuresByIp = new ConcurrentHashMap<>();

    @Autowired
    public LoginRateLimiter(
            Clock clock,
            @Value("${sigesmed.auth.login-max-failures-per-ip:10}") int maxFailures) {
        this(clock, maxFailures, DEFAULT_WINDOW);
    }

    public LoginRateLimiter(Clock clock, int maxFailures, Duration window) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.maxFailures = Math.max(1, maxFailures);
        this.window = window == null ? DEFAULT_WINDOW : window;
    }

    public LoginRateLimiter(int maxFailures) {
        this(Clock.systemUTC(), maxFailures, DEFAULT_WINDOW);
    }

    public boolean isBlocked(String clientIp) {
        String key = normalize(clientIp);
        Deque<Instant> timestamps = failuresByIp.get(key);
        if (timestamps == null) {
            return false;
        }
        Instant cutoff = Instant.now(clock).minus(window);
        synchronized (timestamps) {
            pruneOld(timestamps, cutoff);
            return timestamps.size() >= maxFailures;
        }
    }

    public void recordFailure(String clientIp) {
        String key = normalize(clientIp);
        Instant now = Instant.now(clock);
        Instant cutoff = now.minus(window);
        if (failuresByIp.size() > 10_000) {
            failuresByIp.clear();
        }
        Deque<Instant> timestamps = failuresByIp.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            pruneOld(timestamps, cutoff);
            timestamps.addLast(now);
        }
    }

    public void clear(String clientIp) {
        failuresByIp.remove(normalize(clientIp));
    }

    public void resetAll() {
        failuresByIp.clear();
    }

    private void pruneOld(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
            timestamps.pollFirst();
        }
    }

    private String normalize(String clientIp) {
        return (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
    }
}
