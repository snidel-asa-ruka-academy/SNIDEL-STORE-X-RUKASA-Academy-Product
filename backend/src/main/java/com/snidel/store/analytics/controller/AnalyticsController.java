package com.snidel.store.analytics.controller;

import com.snidel.store.analytics.dto.AnalyticsEventBatchRequest;
import com.snidel.store.analytics.service.AnalyticsService;
import com.snidel.store.order.service.GuestOrderRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final GuestOrderRateLimiter rateLimiter;

    @PostMapping("/batch")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, Integer> ingestBatch(
            @Valid @RequestBody AnalyticsEventBatchRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = httpRequest != null && httpRequest.getRemoteAddr() != null
                ? httpRequest.getRemoteAddr() : "unknown";
        rateLimiter.assertAllowed(ip);
        int accepted = analyticsService.ingestBatch(request, null);
        return Map.of("accepted", accepted);
    }
}
