package com.snidel.store.order.dto.response;

import java.math.BigDecimal;

public record OrderItemResponse(
        Long id,
        Long productId,
        Long variantId,
        String productName,
        String sku,
        String colorName,
        String size,
        String imageUrl,
        BigDecimal unitPrice,
        int quantity,
        BigDecimal lineTotal,
        String fulfillmentGroup
) {
    public OrderItemResponse(
            Long id,
            Long productId,
            Long variantId,
            String productName,
            String sku,
            String colorName,
            String size,
            String imageUrl,
            BigDecimal unitPrice,
            int quantity,
            BigDecimal lineTotal
    ) {
        this(id, productId, variantId, productName, sku, colorName, size, imageUrl,
                unitPrice, quantity, lineTotal, "READY");
    }
}
