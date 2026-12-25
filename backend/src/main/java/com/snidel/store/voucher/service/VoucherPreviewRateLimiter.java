package com.snidel.store.voucher.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window rate limiter protecting voucher preview/apply from brute-force probing.
 */
@Component
public class VoucherPreviewRateLimiter {

    private static final int MAX_REQUESTS = 15;
    private static final long WINDOW_SECONDS = 60L;
    private static final int MAX_KEYS = 2_000;

    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> buckets = new ConcurrentHashMap<>();

    public VoucherPreviewRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public void checkAllowed(String key) {
        String safeKey = (key == null || key.isBlank()) ? "anonymous" : key.trim();
        Instant now = Instant.now(clock);
        Instant cutoff = now.minusSeconds(WINDOW_SECONDS);

        if (buckets.size() > MAX_KEYS) {
            buckets.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    prune(entry.getValue(), cutoff);
                    return entry.getValue().isEmpty();
                }
            });
        }

        Deque<Instant> timestamps = buckets.computeIfAbsent(safeKey, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            prune(timestamps, cutoff);
            if (timestamps.size() >= MAX_REQUESTS) {
                throw new TooManyRequestsException(
                        WINDOW_SECONDS,
                        "Bạn đã thử mã giảm giá quá nhiều lần. Vui lòng chờ 1 phút rồi thử lại."
                );
            }
            timestamps.addLast(now);
        }
    }

    private static void prune(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.removeFirst();
        }
    }
}
