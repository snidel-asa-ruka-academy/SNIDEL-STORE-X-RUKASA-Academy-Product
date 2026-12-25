package com.snidel.store.gift.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * Public gift card view. Never includes any price/amount/payment/order-code field.
 */
public record GiftCardResponse(
        String giftToken,
        String senderName,
        String recipientName,
        String giftMessage,
        String productName,
        String productSlug,
        String primaryImageUrl,
        String editionCode,
        String status,
        List<GiftVariantResponse> availableVariants,
        Instant claimedAt,
        Instant createdAt,
        String cardTheme,
        boolean claimable,
        boolean notReadyYet,
        Instant expiresAt
) {
    public GiftCardResponse(
            String giftToken,
            String senderName,
            String recipientName,
            String giftMessage,
            String productName,
            String productSlug,
            String primaryImageUrl,
            String editionCode,
            String status,
            List<GiftVariantResponse> availableVariants,
            Instant claimedAt,
            Instant createdAt
    ) {
        this(giftToken, senderName, recipientName, giftMessage, productName, productSlug,
                primaryImageUrl, editionCode, status, availableVariants, claimedAt, createdAt,
                "1023", false, false, null);
    }
}
