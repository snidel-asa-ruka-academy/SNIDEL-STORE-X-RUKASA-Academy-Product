package com.snidel.store.order.service;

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
public class GuestOrderRateLimiter {

    static final int MAX_REQUESTS_PER_WINDOW = 10;
    static final Duration WINDOW = Duration.ofSeconds(60);

    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> requestsByIp = new ConcurrentHashMap<>();

    public void assertAllowed(String clientIp) {
        String key = normalize(clientIp);
        Instant now = Instant.now(clock);
        Deque<Instant> requests = requestsByIp.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (requests) {
            pruneExpired(requests, now);
            if (!requests.isEmpty() && requests.size() >= MAX_REQUESTS_PER_WINDOW) {
                long retryAfterSeconds = Math.max(
                        1L, Duration.between(now, requests.peekFirst().plus(WINDOW)).toSeconds());
                throw new TooManyRequestsException(retryAfterSeconds);
            }
            requests.addLast(now);
        }
        cleanupExpired();
    }

    private void cleanupExpired() {
        Instant now = Instant.now(clock);
        requestsByIp.forEach((key, requests) -> {
            synchronized (requests) {
                pruneExpired(requests, now);
                if (requests.isEmpty()) {
                    requestsByIp.remove(key, requests);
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

    private static String normalize(String clientIp) {
        return clientIp == null || clientIp.isBlank() ? "unknown" : clientIp.trim();
    }
}
