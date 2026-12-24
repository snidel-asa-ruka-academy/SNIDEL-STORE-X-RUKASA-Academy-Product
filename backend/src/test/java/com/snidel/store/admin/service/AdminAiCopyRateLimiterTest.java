package com.snidel.store.admin.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminAiCopyRateLimiterTest {

    private static final Instant T0 = Instant.parse("2026-12-25T00:00:00Z");

    @Test
    void allowsTenRequestsPerUserThenThrows429() {
        AdminAiCopyRateLimiter limiter = new AdminAiCopyRateLimiter(Clock.fixed(T0, ZoneOffset.UTC));
        for (int i = 0; i < 10; i++) {
            limiter.assertAllowed("user:staff-1");
        }
        assertThatThrownBy(() -> limiter.assertAllowed("user:staff-1"))
                .isInstanceOf(TooManyRequestsException.class)
                .extracting(ex -> ((TooManyRequestsException) ex).getRetryAfterSeconds())
                .satisfies(retryAfter -> org.assertj.core.api.Assertions.assertThat(retryAfter)
                        .isBetween(1L, 60L));
    }

    @Test
    void differentUsersAreNotLimited() {
        AdminAiCopyRateLimiter limiter = new AdminAiCopyRateLimiter(Clock.fixed(T0, ZoneOffset.UTC));
        for (int i = 0; i < 10; i++) {
            limiter.assertAllowed("user:staff-1");
        }
        assertThatCode(() -> limiter.assertAllowed("user:staff-2"))
                .doesNotThrowAnyException();
    }
}
