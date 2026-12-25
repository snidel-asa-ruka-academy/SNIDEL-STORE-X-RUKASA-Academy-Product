package com.snidel.store.aftersales.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Component
@RequiredArgsConstructor
public class ReturnEvidenceRateLimiter {

    static final int MAX_REQUESTS_PER_WINDOW = 6;
    static final Duration WINDOW = Duration.ofSeconds(60);
    private static final Duration CLEANUP_INTERVAL = Duration.ofSeconds(30);

    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> requestsByClient = new ConcurrentHashMap<>();
    private final AtomicLong lastCleanup = new AtomicLong(0);

    public void assertAllowed(String clientKey) {
        String key = normalize(clientKey);
        Instant now = Instant.now(clock);
        Deque<Instant> requests = requestsByClient.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (requests) {
            pruneExpired(requests, now);
            if (!requests.isEmpty() && requests.size() >= MAX_REQUESTS_PER_WINDOW) {
                long retryAfterSeconds = Math.max(
                        1L, Duration.between(now, requests.peekFirst().plus(WINDOW)).toSeconds());
                throw new TooManyRequestsException(
                        retryAfterSeconds,
                        "Bạn đã tải lên quá nhiều ảnh bằng chứng. Vui lòng thử lại sau ít phút.");
            }
            requests.addLast(now);
        }
        cleanupExpired(now);
    }

    private void cleanupExpired(Instant now) {
        long nowEpochMillis = now.toEpochMilli();
        long last = lastCleanup.get();
        if (nowEpochMillis - last < CLEANUP_INTERVAL.toMillis()) {
            return;
        }
        if (!lastCleanup.compareAndSet(last, nowEpochMillis)) {
            return;
        }
        requestsByClient.forEach((key, requests) -> {
            synchronized (requests) {
                pruneExpired(requests, now);
                if (requests.isEmpty()) {
                    requestsByClient.remove(key, requests);
                }
            }
        });
    }

    private void pruneExpired(Deque<Instant> requests, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!requests.isEmpty() && !requests.peekFirst().isAfter(cutoff)) {
            requests.pollFirst();
        }
    }

    private static String normalize(String clientKey) {
        return clientKey == null || clientKey.isBlank() ? "unknown" : clientKey.trim();
    }
}
