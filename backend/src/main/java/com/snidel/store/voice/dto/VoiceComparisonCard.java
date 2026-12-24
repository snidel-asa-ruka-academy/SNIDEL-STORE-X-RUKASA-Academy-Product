package com.snidel.store.voice.dto;

import java.math.BigDecimal;
import java.util.List;

public record VoiceComparisonCard(
        String title,
        List<Item> items
) {

    public VoiceComparisonCard {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            Long productId,
            String slug,
            String productName,
            BigDecimal basePrice,
            String editionCode,
            String categoryName,
            boolean inStock,
            String highlight
    ) {
    }
}
