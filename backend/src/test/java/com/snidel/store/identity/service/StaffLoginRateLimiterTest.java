package com.snidel.store.identity.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StaffLoginRateLimiterTest {

    private static final Instant T0 = Instant.parse("2026-12-21T00:00:00Z");

    private static Clock fixedAt(Instant instant) {
        return Clock.fixed(instant, ZoneOffset.UTC);
    }

    private static class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant start) {
            this.current = start;
        }

        void advance(Duration duration) {
            current = current.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @Test
    void allowsUpToTenFailures_thenBlocksWithRetryAfter() {
        StaffLoginRateLimiter limiter = new StaffLoginRateLimiter(fixedAt(T0));

        for (int i = 0; i < 10; i++) {
            limiter.recordFailure("203.0.113.10", "Admin@Snidel.VN");
        }

        assertThatThrownBy(() -> limiter.assertNotRateLimited("203.0.113.10", "admin@snidel.vn"))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(ex -> ((TooManyRequestsException) ex).getRetryAfterSeconds())
                .isEqualTo(900L);
    }

    @Test
    void blocksOnlySameIpAndNormalizedEmailKey() {
        StaffLoginRateLimiter limiter = new StaffLoginRateLimiter(fixedAt(T0));
        for (int i = 0; i < 10; i++) {
            limiter.recordFailure("203.0.113.10", "admin@snidel.vn");
        }

        assertThatCode(() -> limiter.assertNotRateLimited("203.0.113.11", "admin@snidel.vn"))
                .doesNotThrowAnyException();
        assertThatCode(() -> limiter.assertNotRateLimited("203.0.113.10", "other@snidel.vn"))
                .doesNotThrowAnyException();
    }

    @Test
    void successfulLoginResetsCounter() {
        StaffLoginRateLimiter limiter = new StaffLoginRateLimiter(fixedAt(T0));
        for (int i = 0; i < 10; i++) {
            limiter.recordFailure("203.0.113.10", "admin@snidel.vn");
        }

        limiter.reset("203.0.113.10", "ADMIN@SNIDEL.VN");

        assertThatCode(() -> limiter.assertNotRateLimited("203.0.113.10", "admin@snidel.vn"))
                .doesNotThrowAnyException();
    }

    @Test
    void expiredFailuresArePrunedAfterWindow() {
        MutableClock clock = new MutableClock(T0);
        StaffLoginRateLimiter limiter = new StaffLoginRateLimiter(clock);
        for (int i = 0; i < 10; i++) {
            limiter.recordFailure("203.0.113.10", "admin@snidel.vn");
        }

        clock.advance(Duration.ofMinutes(16));

        assertThatCode(() -> limiter.assertNotRateLimited("203.0.113.10", "admin@snidel.vn"))
                .doesNotThrowAnyException();
    }
}
