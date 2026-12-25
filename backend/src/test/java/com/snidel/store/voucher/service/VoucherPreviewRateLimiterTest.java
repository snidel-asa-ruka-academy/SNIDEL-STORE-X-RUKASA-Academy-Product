package com.snidel.store.voucher.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoucherPreviewRateLimiterTest {

    private static final Instant T0 = Instant.parse("2026-12-21T00:00:00Z");

    private static final class MutableClock extends Clock {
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
    void fifteenRequestsPassThenSixteenthIsRateLimited() {
        VoucherPreviewRateLimiter limiter = new VoucherPreviewRateLimiter(new MutableClock(T0));

        for (int i = 0; i < 15; i++) {
            assertThatCode(() -> limiter.checkAllowed("1.2.3.4")).doesNotThrowAnyException();
        }

        assertThatThrownBy(() -> limiter.checkAllowed("1.2.3.4"))
                .isInstanceOf(TooManyRequestsException.class)
                .satisfies(ex -> {
                    TooManyRequestsException rateLimited = (TooManyRequestsException) ex;
                    assertThat(rateLimited.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(rateLimited.getCode()).isEqualTo("RATE_LIMITED");
                });
    }

    @Test
    void separateCallerKeyIsNotAffected() {
        VoucherPreviewRateLimiter limiter = new VoucherPreviewRateLimiter(new MutableClock(T0));

        for (int i = 0; i < 15; i++) {
            limiter.checkAllowed("caller-a");
        }

        assertThatThrownBy(() -> limiter.checkAllowed("caller-a"))
                .isInstanceOf(TooManyRequestsException.class);
        assertThatCode(() -> limiter.checkAllowed("caller-b")).doesNotThrowAnyException();
    }

    @Test
    void advancingClockPastWindowResetsBucket() {
        MutableClock clock = new MutableClock(T0);
        VoucherPreviewRateLimiter limiter = new VoucherPreviewRateLimiter(clock);

        for (int i = 0; i < 15; i++) {
            limiter.checkAllowed("1.2.3.4");
        }
        assertThatThrownBy(() -> limiter.checkAllowed("1.2.3.4"))
                .isInstanceOf(TooManyRequestsException.class);

        clock.advance(Duration.ofSeconds(61));

        assertThatCode(() -> limiter.checkAllowed("1.2.3.4")).doesNotThrowAnyException();
    }
}
