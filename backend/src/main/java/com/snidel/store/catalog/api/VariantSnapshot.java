package com.snidel.store.catalog.api;

import java.math.BigDecimal;
import java.time.Instant;

public record VariantSnapshot(
        Long variantId,
        Long productId,
        String productName,
        String productSlug,
        String sku,
        String colorName,
        String size,
        String imageUrl,
        BigDecimal unitPrice,
        int stock,
        boolean active,
        boolean isPreorder,
        Instant preorderReleaseAt,
        Integer preorderDepositPercent
) {
    public VariantSnapshot(
            Long variantId,
            Long productId,
            String productName,
            String productSlug,
            String sku,
            String colorName,
            String size,
            String imageUrl,
            BigDecimal unitPrice,
            int stock,
            boolean active
    ) {
        this(variantId, productId, productName, productSlug, sku, colorName, size, imageUrl,
                unitPrice, stock, active, false, null, null);
    }
}
