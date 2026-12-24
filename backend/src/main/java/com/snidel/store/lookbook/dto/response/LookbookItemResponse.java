package com.snidel.store.lookbook.dto.response;

import com.snidel.store.catalog.domain.EditLabel;

import java.math.BigDecimal;

public record LookbookItemResponse(
        Long productId,
        String slug,
        String name,
        BigDecimal basePrice,
        String editionCode,
        EditLabel editLabel,
        String primaryImageUrl,
        String note,
        int displayOrder
) {
}
