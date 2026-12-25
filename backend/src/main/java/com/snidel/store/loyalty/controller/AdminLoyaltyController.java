package com.snidel.store.loyalty.controller;

import com.snidel.store.loyalty.dto.request.AdminAdjustStoreCreditRequest;
import com.snidel.store.loyalty.dto.response.LoyaltyOverviewResponse;
import com.snidel.store.loyalty.service.LoyaltyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/customers/{userId}")
@RequiredArgsConstructor
public class AdminLoyaltyController {

    private final LoyaltyService loyaltyService;

    @GetMapping("/loyalty")
    @PreAuthorize("hasAnyRole('ADMIN', 'CSKH')")
    public LoyaltyOverviewResponse getCustomerLoyalty(@PathVariable Long userId) {
        return loyaltyService.getAdminCustomerOverview(userId);
    }

    @PostMapping("/store-credit/adjust")
    @PreAuthorize("hasRole('ADMIN')")
    public LoyaltyOverviewResponse adjustStoreCredit(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long userId,
            @Valid @RequestBody AdminAdjustStoreCreditRequest request
    ) {
        return loyaltyService.adminAdjustStoreCredit(
                jwt.getSubject(),
                userId,
                request.amountDelta(),
                request.note()
        );
    }
}
