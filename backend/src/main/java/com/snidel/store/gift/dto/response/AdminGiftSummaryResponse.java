package com.snidel.store.gift.dto.response;

import java.time.Instant;

public record AdminGiftSummaryResponse(
        Long id,
        String giftToken,
        String status,
        String senderName,
        String productSlug,
        String productTitle,
        String recipientName,
        String selectedColor,
        String selectedSize,
        Instant createdAt,
        Instant claimedAt
) {
}
