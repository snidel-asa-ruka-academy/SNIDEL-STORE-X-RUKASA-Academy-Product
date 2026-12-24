package com.snidel.store.restock.dto.response;

public record RestockVariantSummaryResponse(
        Long variantId,
        Long productId,
        String productName,
        String productSlug,
        String sku,
        String colorName,
        String size,
        Integer currentStock,
        long waitingCount
) {
}
