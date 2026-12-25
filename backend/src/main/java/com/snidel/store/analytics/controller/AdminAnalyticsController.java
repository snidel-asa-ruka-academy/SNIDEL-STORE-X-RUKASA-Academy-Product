package com.snidel.store.analytics.controller;

import com.snidel.store.analytics.dto.FunnelAnalyticsResponse;
import com.snidel.store.analytics.service.AnalyticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/analytics")
@PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminAnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping("/funnel")
    public FunnelAnalyticsResponse funnel(@RequestParam(defaultValue = "30") int days) {
        return analyticsService.getFunnel(days);
    }
}
