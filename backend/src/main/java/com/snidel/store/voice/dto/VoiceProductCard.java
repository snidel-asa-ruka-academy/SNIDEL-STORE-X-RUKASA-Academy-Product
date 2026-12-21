package com.snidel.store.voice.dto;

import com.snidel.store.catalog.dto.response.ProductSummaryResponse;

import java.math.BigDecimal;

public record VoiceProductCard(
        Long id,
        String name,
        String slug,
        String editionCode,
        BigDecimal basePrice,
        String primaryImageUrl,
        boolean inStock
) {
    public static VoiceProductCard from(ProductSummaryResponse product) {
        return new VoiceProductCard(
                product.id(),
                product.name(),
                product.slug(),
                product.editionCode(),
                product.basePrice(),
                product.primaryImageUrl(),
                product.inStock()
        );
    }
}
