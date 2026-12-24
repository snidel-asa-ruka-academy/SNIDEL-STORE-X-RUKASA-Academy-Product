package com.snidel.store.voice.dto;

import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record VoiceAction(
        String type,
        String slug,
        String productName,
        Long productId,
        Long variantId,
        String sku,
        String colorName,
        String colorHex,
        String size,
        String imageUrl,
        BigDecimal unitPrice,
        Integer quantity,
        Integer availableStock,
        String editionCode,
        String categorySlug,
        BigDecimal maxPrice,
        String sort,
        String searchQuery
) {

    public VoiceAction(
            String type,
            String slug,
            String productName,
            Long productId,
            Long variantId,
            String sku,
            String colorName,
            String colorHex,
            String size,
            String imageUrl,
            BigDecimal unitPrice,
            Integer quantity,
            Integer availableStock
    ) {
        this(type, slug, productName, productId, variantId, sku, colorName, colorHex,
                size, imageUrl, unitPrice, quantity, availableStock, null, null, null, null, null);
    }

    public static VoiceAction openProduct(ProductSummaryResponse product) {
        return new VoiceAction(
                "OPEN_PRODUCT",
                product.slug(),
                product.name(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    public static VoiceAction addToCart(
            ProductSummaryResponse product,
            ProductVariantResponse variant,
            int quantity
    ) {
        int upper = Math.min(20, Math.max(1, variant.stock()));
        int clamped = Math.max(1, Math.min(quantity, upper));
        return new VoiceAction(
                "ADD_TO_CART",
                product.slug(),
                product.name(),
                product.id(),
                variant.id(),
                variant.sku(),
                variant.colorName(),
                variant.colorHex(),
                variant.size(),
                product.primaryImageUrl(),
                variant.price(),
                clamped,
                variant.stock(),
                null,
                null,
                null,
                null,
                null
        );
    }

    public static VoiceAction filterCatalog(
            String editionCode,
            String categorySlug,
            BigDecimal maxPrice,
            String size,
            String sort,
            String searchQuery
    ) {
        return new VoiceAction(
                "FILTER_CATALOG",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                size,
                null,
                null,
                null,
                null,
                editionCode,
                categorySlug,
                maxPrice,
                sort,
                searchQuery
        );
    }
}
