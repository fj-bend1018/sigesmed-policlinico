package com.sigesmed.api.service.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class LoginRateLimiterTest {

    private static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration d) {
            current = current.plus(d);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return current; }
    }

    @Test
    void controlaVentanaDeslizanteYResetYNormalizaIpNula() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
        LoginRateLimiter limiter = new LoginRateLimiter(clock, 3, Duration.ofSeconds(60));

        assertFalse(limiter.isBlocked(null));
        limiter.recordFailure("   ");
        limiter.recordFailure(null);
        limiter.recordFailure("unknown");
        assertTrue(limiter.isBlocked("unknown"));

        // Al avanzar más allá de la ventana, las fallas previas expiran
        clock.advance(Duration.ofSeconds(65));
        assertFalse(limiter.isBlocked("unknown"));

        // Clear y resetAll
        limiter.recordFailure("1.2.3.4");
        limiter.clear("1.2.3.4");
        assertFalse(limiter.isBlocked("1.2.3.4"));
        limiter.recordFailure("5.6.7.8");
        limiter.resetAll();
        assertFalse(limiter.isBlocked("5.6.7.8"));

        // Constructor con nulls aplica defaults seguros
        LoginRateLimiter defaults = new LoginRateLimiter(null, 0, null);
        assertFalse(defaults.isBlocked("10.0.0.1"));
    }
}
