package com.snidel.store.lookbook.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record LookbookReferralResponse(
        Long id,
        String shareSlug,
        String orderCode,
        String status,
        String rewardVoucherCode,
        BigDecimal rewardCreditAmount,
        Instant createdAt
) {
    public LookbookReferralResponse(
            Long id,
            String shareSlug,
            String orderCode,
            String status,
            String rewardVoucherCode,
            Instant createdAt
    ) {
        this(id, shareSlug, orderCode, status, rewardVoucherCode, BigDecimal.ZERO, createdAt);
    }
}
