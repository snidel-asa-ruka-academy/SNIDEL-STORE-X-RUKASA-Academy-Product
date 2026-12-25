package com.snidel.store.admin.controller;

import com.snidel.store.admin.dto.response.MerchandisingInsightsResponse;
import com.snidel.store.admin.service.MerchandisingInsightsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/insights")
@PreAuthorize("hasAnyRole('ADMIN', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminInsightsController {

    private final MerchandisingInsightsService merchandisingInsightsService;

    @GetMapping("/merchandising")
    public MerchandisingInsightsResponse getMerchandisingInsights() {
        return merchandisingInsightsService.getInsights();
    }
}
