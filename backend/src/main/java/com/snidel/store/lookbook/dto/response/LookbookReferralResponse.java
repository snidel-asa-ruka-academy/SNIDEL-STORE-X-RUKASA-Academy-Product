package com.snidel.store.lookbook.dto.response;

import java.time.Instant;

public record LookbookReferralResponse(
        Long id,
        String shareSlug,
        String orderCode,
        String status,
        String rewardVoucherCode,
        Instant createdAt
) {
}
