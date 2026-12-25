package com.snidel.store.catalog.dto.response;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ProductDetailResponse(
        Long id,
        String name,
        String slug,
        CategoryResponse category,
        String editionCode,
        EditLabel editLabel,
        String description,
        String stylingNote,
        BigDecimal basePrice,
        CatalogStatus status,
        List<ProductVariantResponse> variants,
        List<ProductImageResponse> images,
        boolean isPreorder,
        Instant preorderReleaseAt,
        Integer preorderDepositPercent
) {
    public ProductDetailResponse(
            Long id,
            String name,
            String slug,
            CategoryResponse category,
            String editionCode,
            EditLabel editLabel,
            String description,
            String stylingNote,
            BigDecimal basePrice,
            CatalogStatus status,
            List<ProductVariantResponse> variants,
            List<ProductImageResponse> images
    ) {
        this(id, name, slug, category, editionCode, editLabel, description, stylingNote, basePrice,
                status, variants, images, false, null, null);
    }

    public static ProductDetailResponse of(
            Product product,
            Category category,
            List<ProductVariantResponse> variants,
            List<ProductImageResponse> images
    ) {
        return new ProductDetailResponse(
                product.getId(),
                product.getName(),
                product.getSlug(),
                CategoryResponse.from(category),
                product.getEditionCode(),
                product.getEditLabel(),
                product.getDescription(),
                product.getStylingNote(),
                product.getBasePrice(),
                product.getStatus(),
                variants,
                images,
                product.isPreorder(),
                product.getPreorderReleaseAt(),
                product.getPreorderDepositPercent()
        );
    }
}
