package com.snidel.store.catalog.dto.response;

import java.util.List;

public record VibeSearchResponse(
        String query,
        String mode,
        String summary,
        List<Item> items
) {

    public VibeSearchResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            ProductSummaryResponse product,
            int matchScore,
            String matchReason,
            List<String> vibeTags
    ) {

        public Item {
            vibeTags = vibeTags == null ? List.of() : List.copyOf(vibeTags);
        }
    }
}
