package com.snidel.store.catalog.controller;

import com.snidel.store.catalog.domain.EditLabel;
import com.snidel.store.catalog.dto.response.CategoryResponse;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.service.CatalogService;
import com.snidel.store.shared.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CatalogController {

    private final CatalogService catalogService;

    @GetMapping("/categories")
    public List<CategoryResponse> listPublicCategories() {
        return catalogService.listPublicCategories();
    }

    @GetMapping("/products")
    public PageResponse<ProductSummaryResponse> listPublicProducts(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String categorySlug,
            @RequestParam(required = false) String editionCode,
            @RequestParam(required = false) EditLabel editLabel,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) String variantSize,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        return catalogService.listPublicProducts(
                q, categorySlug, editionCode, editLabel, minPrice, maxPrice, variantSize, page, size, sort
        );
    }

    @GetMapping("/products/{slug}")
    public ProductDetailResponse getPublicProductBySlug(@PathVariable String slug) {
        return catalogService.getPublicProductBySlug(slug);
    }
}
