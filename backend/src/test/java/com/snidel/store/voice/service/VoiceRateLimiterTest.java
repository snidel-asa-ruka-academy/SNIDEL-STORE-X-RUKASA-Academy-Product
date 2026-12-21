package com.snidel.store.voice.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoiceRateLimiterTest {

    private static final Instant T0 = Instant.parse("2026-12-21T00:00:00Z");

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
    void allowsFifteenRequestsThenThrowsWithRetryAfter() {
        VoiceRateLimiter limiter = new VoiceRateLimiter(Clock.fixed(T0, ZoneOffset.UTC));
        for (int i = 0; i < 15; i++) {
            limiter.assertAllowed("203.0.113.20");
        }
        assertThatThrownBy(() -> limiter.assertAllowed("203.0.113.20"))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(ex -> ((TooManyRequestsException) ex).getRetryAfterSeconds())
                .satisfies(retryAfter -> assertThat(retryAfter).isBetween(1L, 60L));
    }

    @Test
    void differentIpIsNotLimited() {
        VoiceRateLimiter limiter = new VoiceRateLimiter(Clock.fixed(T0, ZoneOffset.UTC));
        for (int i = 0; i < 15; i++) {
            limiter.assertAllowed("203.0.113.20");
        }
        assertThatCode(() -> limiter.assertAllowed("203.0.113.21"))
                .doesNotThrowAnyException();
    }

    @Test
    void resetsAfterSixtySeconds() {
        MutableClock clock = new MutableClock(T0);
        VoiceRateLimiter limiter = new VoiceRateLimiter(clock);
        for (int i = 0; i < 15; i++) {
            limiter.assertAllowed("203.0.113.20");
        }
        assertThatThrownBy(() -> limiter.assertAllowed("203.0.113.20"))
                .isInstanceOf(TooManyRequestsException.class);

        clock.advance(Duration.ofSeconds(61));

        assertThatCode(() -> limiter.assertAllowed("203.0.113.20"))
                .doesNotThrowAnyException();
    }
}
