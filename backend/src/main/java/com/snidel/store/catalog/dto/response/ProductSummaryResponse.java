package com.snidel.store.catalog.dto.response;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;

import java.math.BigDecimal;

public record ProductSummaryResponse(
        Long id,
        String name,
        String slug,
        String categoryName,
        String editionCode,
        EditLabel editLabel,
        BigDecimal basePrice,
        String primaryImageUrl,
        boolean inStock,
        int totalStock,
        CatalogStatus status,
        String secondaryImageUrl
) {
    public ProductSummaryResponse(
            Long id,
            String name,
            String slug,
            String categoryName,
            String editionCode,
            EditLabel editLabel,
            BigDecimal basePrice,
            String primaryImageUrl,
            boolean inStock,
            int totalStock,
            CatalogStatus status
    ) {
        this(id, name, slug, categoryName, editionCode, editLabel, basePrice, primaryImageUrl, inStock, totalStock, status, null);
    }

    public ProductSummaryResponse(
            Long id,
            String name,
            String slug,
            String categoryName,
            String editionCode,
            EditLabel editLabel,
            BigDecimal basePrice,
            String primaryImageUrl,
            boolean inStock,
            CatalogStatus status
    ) {
        this(id, name, slug, categoryName, editionCode, editLabel, basePrice, primaryImageUrl, inStock, 0, status, null);
    }
}
