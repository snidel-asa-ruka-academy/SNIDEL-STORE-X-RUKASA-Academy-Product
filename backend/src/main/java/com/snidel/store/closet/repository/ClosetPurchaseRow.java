package com.snidel.store.closet.repository;

import java.time.Instant;

public record ClosetPurchaseRow(
        Long productId,
        String productName,
        String color,
        String size,
        String imageUrl,
        String orderCode,
        Instant purchasedAt
) {
}
