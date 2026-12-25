package com.snidel.store.loyalty.controller;

import com.snidel.store.loyalty.dto.request.RedeemPointsRequest;
import com.snidel.store.loyalty.dto.response.LoyaltyOverviewResponse;
import com.snidel.store.loyalty.dto.response.LoyaltyTxResponse;
import com.snidel.store.loyalty.service.LoyaltyService;
import com.snidel.store.shared.dto.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/loyalty")
@RequiredArgsConstructor
public class LoyaltyController {

    private final LoyaltyService loyaltyService;

    @GetMapping("/me")
    public LoyaltyOverviewResponse getMyOverview(@AuthenticationPrincipal Jwt jwt) {
        return loyaltyService.getMyOverview(jwt.getSubject());
    }

    @GetMapping("/transactions")
    public PageResponse<LoyaltyTxResponse> getMyTransactions(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "POINTS") String type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return loyaltyService.getMyTransactions(jwt.getSubject(), type, page, size);
    }

    @PostMapping("/redeem-points")
    public LoyaltyOverviewResponse redeemPoints(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RedeemPointsRequest request
    ) {
        return loyaltyService.redeemPoints(jwt.getSubject(), request.points());
    }
}
