package com.snidel.store.admin.controller;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.dto.request.AddProductImageRequest;
import com.snidel.store.catalog.dto.request.UpdateProductImageRequest;
import com.snidel.store.catalog.dto.request.UpsertCategoryRequest;
import com.snidel.store.catalog.dto.request.UpsertProductRequest;
import com.snidel.store.catalog.dto.request.UpsertVariantRequest;
import com.snidel.store.catalog.dto.response.CategoryResponse;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductImageResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.dto.response.ProductVariantResponse;
import com.snidel.store.catalog.dto.response.StockMovementResponse;
import com.snidel.store.shared.dto.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminCatalogController {

    private static final int MAX_PAGE_SIZE = 50;

    private final CatalogApi catalogApi;

    @GetMapping("/categories")
    public List<CategoryResponse> listAdminCategories() {
        return catalogApi.listAdminCategories();
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse createCategory(@Valid @RequestBody UpsertCategoryRequest request) {
        return catalogApi.createCategory(request);
    }

    @PatchMapping("/categories/{categoryId}")
    public CategoryResponse updateCategory(
            @PathVariable Long categoryId,
            @Valid @RequestBody UpsertCategoryRequest request
    ) {
        return catalogApi.updateCategory(categoryId, request);
    }

    @GetMapping("/products")
    public PageResponse<ProductSummaryResponse> listAdminProducts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        return catalogApi.listAdminProducts(PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductDetailResponse createProduct(@Valid @RequestBody UpsertProductRequest request) {
        return catalogApi.createProduct(request);
    }

    @PatchMapping("/products/{productId}")
    public ProductDetailResponse updateProduct(
            @PathVariable Long productId,
            @Valid @RequestBody UpsertProductRequest request
    ) {
        return catalogApi.updateProduct(productId, request);
    }

    @DeleteMapping("/products/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void softDeleteProduct(@PathVariable Long productId) {
        catalogApi.softDeleteProduct(productId);
    }

    @PostMapping("/products/{productId}/variants")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductVariantResponse createVariant(
            @PathVariable Long productId,
            @Valid @RequestBody UpsertVariantRequest request
    ) {
        return catalogApi.createVariant(productId, request);
    }

    @PatchMapping("/variants/{variantId}")
    public ProductVariantResponse updateVariant(
            @PathVariable Long variantId,
            @Valid @RequestBody UpsertVariantRequest request
    ) {
        return catalogApi.updateVariant(variantId, request);
    }

    @PostMapping("/products/{productId}/images")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductImageResponse addProductImage(
            @PathVariable Long productId,
            @Valid @RequestBody AddProductImageRequest request
    ) {
        return catalogApi.addProductImage(productId, request);
    }

    @PatchMapping("/products/{productId}/images/{imageId}")
    public ProductImageResponse updateProductImage(
            @PathVariable Long productId,
            @PathVariable Long imageId,
            @Valid @RequestBody UpdateProductImageRequest request
    ) {
        return catalogApi.updateProductImage(productId, imageId, request);
    }

    @DeleteMapping("/products/{productId}/images/{imageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProductImage(
            @PathVariable Long productId,
            @PathVariable Long imageId
    ) {
        catalogApi.deleteProductImage(productId, imageId);
    }

    @GetMapping("/variants/{variantId}/stock-movements")
    public List<StockMovementResponse> listVariantStockMovements(@PathVariable Long variantId) {
        return catalogApi.listVariantStockMovements(variantId);
    }
}
