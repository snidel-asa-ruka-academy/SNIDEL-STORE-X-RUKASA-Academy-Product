package com.snidel.store.gift.dto.response;

import java.time.Instant;

public record GiftCreatedResponse(
        String giftToken,
        String status,
        String productName,
        String recipientName,
        Instant createdAt
) {
}
