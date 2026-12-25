package com.snidel.store.tryon.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TryOnRateLimiterTest {

    private static final Instant T0 = Instant.parse("2026-12-25T00:00:00Z");

    @Test
    void allowsSixRequestsPerIpThenThrows429() {
        TryOnRateLimiter limiter = new TryOnRateLimiter(Clock.fixed(T0, ZoneOffset.UTC));
        for (int i = 0; i < 6; i++) {
            limiter.assertAllowed("ip:10.0.0.1");
        }
        assertThatThrownBy(() -> limiter.assertAllowed("ip:10.0.0.1"))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(ex -> ((TooManyRequestsException) ex).getRetryAfterSeconds())
                .satisfies(retryAfter -> assertThat(retryAfter).isBetween(1L, 60L));
    }

    @Test
    void differentIpsAreNotLimited() {
        TryOnRateLimiter limiter = new TryOnRateLimiter(Clock.fixed(T0, ZoneOffset.UTC));
        for (int i = 0; i < 6; i++) {
            limiter.assertAllowed("ip:10.0.0.1");
        }
        assertThatCode(() -> limiter.assertAllowed("ip:10.0.0.2"))
                .doesNotThrowAnyException();
    }
}
