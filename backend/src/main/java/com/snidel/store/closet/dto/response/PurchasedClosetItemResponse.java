package com.snidel.store.closet.dto.response;

import java.time.Instant;

public record PurchasedClosetItemResponse(
        Long productId,
        String productName,
        String productSlug,
        String color,
        String size,
        String imageUrl,
        String orderCode,
        Instant purchasedAt
) {
}
