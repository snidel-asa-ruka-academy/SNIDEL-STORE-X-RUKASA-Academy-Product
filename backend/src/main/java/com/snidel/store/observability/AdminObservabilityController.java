package com.snidel.store.observability;

import com.snidel.store.notification.outbox.NotificationOutboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/observability")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminObservabilityController {

    private final ApiMetricsService metricsService;
    private final ObjectProvider<NotificationOutboxService> outboxServiceProvider;

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long maxMb = rt.maxMemory() / (1024 * 1024);

        Map<String, Object> body = new LinkedHashMap<>(metricsService.snapshot());
        body.put("heapUsedMb", usedMb);
        body.put("heapMaxMb", maxMb);
        NotificationOutboxService outbox = outboxServiceProvider.getIfAvailable();
        if (outbox != null) {
            body.put("outboxCounts", outbox.statusCounts());
        }
        return body;
    }
}
