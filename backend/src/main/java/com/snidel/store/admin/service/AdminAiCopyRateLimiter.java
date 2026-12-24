package com.snidel.store.admin.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
public class AdminAiCopyRateLimiter {

    static final int MAX_REQUESTS_PER_WINDOW = 10;
    static final Duration WINDOW = Duration.ofSeconds(60);

    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> requestsByUser = new ConcurrentHashMap<>();

    public void assertAllowed(String userKey) {
        String key = normalize(userKey);
        Instant now = Instant.now(clock);
        Deque<Instant> requests = requestsByUser.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (requests) {
            pruneExpired(requests, now);
            if (!requests.isEmpty() && requests.size() >= MAX_REQUESTS_PER_WINDOW) {
                long retryAfterSeconds = Math.max(
                        1L, Duration.between(now, requests.peekFirst().plus(WINDOW)).toSeconds());
                throw new TooManyRequestsException(
                        retryAfterSeconds,
                        "Bạn đã gửi quá nhiều yêu cầu gợi ý AI. Vui lòng thử lại sau ít phút.");
            }
            requests.addLast(now);
        }
        cleanupExpired(now);
    }

    private void cleanupExpired(Instant now) {
        requestsByUser.forEach((key, requests) -> {
            synchronized (requests) {
                pruneExpired(requests, now);
                if (requests.isEmpty()) {
                    requestsByUser.remove(key, requests);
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

    private static String normalize(String userKey) {
        return userKey == null || userKey.isBlank() ? "unknown" : userKey.trim();
    }
}
