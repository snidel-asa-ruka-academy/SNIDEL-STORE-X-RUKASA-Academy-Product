package com.snidel.store.notification.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Retries due PENDING outbox records every 5 minutes.
 */
@Component
@RequiredArgsConstructor
public class NotificationOutboxScheduler {

    private final NotificationOutboxService outboxService;

    @Scheduled(fixedDelay = 300_000L, initialDelay = 60_000L)
    public void drainPending() {
        outboxService.processPending(20);
    }
}
