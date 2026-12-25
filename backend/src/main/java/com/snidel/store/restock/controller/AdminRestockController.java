package com.snidel.store.restock.controller;

import com.snidel.store.restock.dto.response.AdminRestockSubscriptionResponse;
import com.snidel.store.restock.dto.response.RestockVariantSummaryResponse;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.service.RestockSubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/restock-subscriptions")
@PreAuthorize("hasAnyRole('ADMIN', 'CSKH', 'MERCHANDISER')")
@RequiredArgsConstructor
public class AdminRestockController {

    private final RestockSubscriptionService subscriptionService;

    @GetMapping
    public List<AdminRestockSubscriptionResponse> listSubscriptions(
            @RequestParam(required = false) RestockStatus status
    ) {
        return subscriptionService.listAdminSubscriptions(status);
    }

    @GetMapping("/summary")
    public List<RestockVariantSummaryResponse> summarizeWaiting() {
        return subscriptionService.summarizeWaitingByVariant();
    }

    @PatchMapping("/{id}/notify")
    public AdminRestockSubscriptionResponse notifySubscription(@PathVariable Long id) {
        return subscriptionService.notifySubscription(id);
    }

    @PostMapping("/notify-variant/{variantId}")
    public List<AdminRestockSubscriptionResponse> notifyVariant(@PathVariable Long variantId) {
        return subscriptionService.notifyVariant(variantId);
    }
}
