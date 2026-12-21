package com.snidel.store.identity.service;

import com.snidel.store.shared.exception.TooManyRequestsException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
public class StaffLoginRateLimiter {

    static final int MAX_FAILED_ATTEMPTS = 10;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> failuresByKey = new ConcurrentHashMap<>();

    public void assertNotRateLimited(String clientIp, String email) {
        String key = key(clientIp, email);
        Instant now = Instant.now(clock);
        Deque<Instant> failures = failuresByKey.get(key);
        if (failures == null) {
            return;
        }
        synchronized (failures) {
            pruneExpired(failures, now);
            if (failures.isEmpty()) {
                failuresByKey.remove(key, failures);
                return;
            }
            if (failures.size() >= MAX_FAILED_ATTEMPTS) {
                long retryAfterSeconds = Math.max(1L, Duration.between(now, failures.peekFirst().plus(WINDOW)).toSeconds());
                throw new TooManyRequestsException(retryAfterSeconds);
            }
        }
    }

    public void recordFailure(String clientIp, String email) {
        String key = key(clientIp, email);
        Instant now = Instant.now(clock);
        Deque<Instant> failures = failuresByKey.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (failures) {
            pruneExpired(failures, now);
            failures.addLast(now);
        }
        cleanupExpired();
    }

    public void reset(String clientIp, String email) {
        failuresByKey.remove(key(clientIp, email));
    }

    private void cleanupExpired() {
        Instant now = Instant.now(clock);
        failuresByKey.forEach((key, failures) -> {
            synchronized (failures) {
                pruneExpired(failures, now);
                if (failures.isEmpty()) {
                    failuresByKey.remove(key, failures);
                }
            }
        });
    }

    private void pruneExpired(Deque<Instant> failures, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!failures.isEmpty() && !failures.peekFirst().isAfter(cutoff)) {
            failures.pollFirst();
        }
    }

    private static String key(String clientIp, String email) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        String ip = clientIp == null || clientIp.isBlank() ? "unknown" : clientIp.trim();
        return ip + "|" + normalizedEmail;
    }
}
