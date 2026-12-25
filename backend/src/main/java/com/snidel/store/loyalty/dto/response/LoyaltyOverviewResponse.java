package com.snidel.store.loyalty.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record LoyaltyOverviewResponse(
        String tier,
        String tierDisplayName,
        BigDecimal lifetimeSpend,
        int pointsBalance,
        BigDecimal storeCreditBalance,
        BigDecimal pointsMultiplier,
        int earlyAccessHours,
        boolean freeShipping,
        String nextTier,
        String nextTierDisplayName,
        BigDecimal amountToNextTier,
        int pointsPerRedeemUnit,
        BigDecimal redeemUnitValueVnd,
        Instant updatedAt
) {
}
