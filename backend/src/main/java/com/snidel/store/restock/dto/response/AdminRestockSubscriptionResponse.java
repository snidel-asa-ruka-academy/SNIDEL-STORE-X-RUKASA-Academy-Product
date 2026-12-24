package com.snidel.store.restock.dto.response;

import com.snidel.store.restock.entity.RestockStatus;

import java.time.Instant;

public record AdminRestockSubscriptionResponse(
        Long id,
        Long productId,
        String productName,
        String productSlug,
        Long variantId,
        String sku,
        String colorName,
        String size,
        Integer currentStock,
        String email,
        RestockStatus status,
        Instant createdAt,
        Instant notifiedAt
) {
}
