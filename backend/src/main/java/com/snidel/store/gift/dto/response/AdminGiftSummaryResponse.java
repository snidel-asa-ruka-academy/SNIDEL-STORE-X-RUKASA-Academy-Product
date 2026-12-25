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
        Instant claimedAt,
        String cardTheme,
        String paymentStatus,
        String orderCode,
        Instant scheduledSendAt,
        Instant expiresAt
) {
    public AdminGiftSummaryResponse(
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
        this(id, giftToken, status, senderName, productSlug, productTitle, recipientName,
                selectedColor, selectedSize, createdAt, claimedAt, "1023", "UNPAID", null, null, null);
    }
}
