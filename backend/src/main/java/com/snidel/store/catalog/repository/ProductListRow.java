package com.snidel.store.catalog.repository;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductListRow(
        Long id,
        String name,
        String slug,
        String categoryName,
        String editionCode,
        EditLabel editLabel,
        BigDecimal basePrice,
        CatalogStatus status,
        boolean isPreorder,
        Instant preorderReleaseAt,
        Integer preorderDepositPercent
) {
    public ProductListRow(
            Long id,
            String name,
            String slug,
            String categoryName,
            String editionCode,
            EditLabel editLabel,
            BigDecimal basePrice,
            CatalogStatus status
    ) {
        this(id, name, slug, categoryName, editionCode, editLabel, basePrice, status, false, null, null);
    }
}
