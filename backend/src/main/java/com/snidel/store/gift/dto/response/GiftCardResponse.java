package com.snidel.store.gift.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * Public gift card view. Never includes any price field.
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
        Instant createdAt
) {
}
