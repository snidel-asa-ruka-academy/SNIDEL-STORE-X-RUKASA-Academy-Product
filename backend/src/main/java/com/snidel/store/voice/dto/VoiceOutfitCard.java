package com.snidel.store.voice.dto;

import java.math.BigDecimal;
import java.util.List;

public record VoiceOutfitCard(
        String title,
        String reason,
        List<Item> items
) {

    public VoiceOutfitCard {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            Long productId,
            String slug,
            String productName,
            BigDecimal basePrice,
            String imageUrl,
            Long selectedVariantId,
            List<Variant> variants
    ) {

        public Item {
            variants = variants == null ? List.of() : List.copyOf(variants);
        }
    }

    public record Variant(
            Long variantId,
            String sku,
            String colorName,
            String colorHex,
            String size,
            BigDecimal price,
            int stock
    ) {
    }
}
