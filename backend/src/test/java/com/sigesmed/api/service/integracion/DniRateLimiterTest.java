package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class DniRateLimiterTest {

    @Test
    void allow_manejaIpNulaBlancaYExpiracionDeVentanaDeslizante() {
        AtomicReference<Instant> nowRef = new AtomicReference<>(Instant.parse("2026-12-04T15:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return nowRef.get(); }
        };

        DniRateLimiter limiter = new DniRateLimiter(mutableClock, 2, Duration.ofSeconds(60));
        assertTrue(limiter.allow(null));
        assertTrue(limiter.allow("   "));
        assertFalse(limiter.allow(""));

        // Avanza 61 segundos -> expiran timestamps viejos y vuelve a permitir
        nowRef.set(nowRef.get().plusSeconds(61));
        assertTrue(limiter.allow(null));
    }
}
