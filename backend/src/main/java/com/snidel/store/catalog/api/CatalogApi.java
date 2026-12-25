package com.snidel.store.catalog.api;

import com.snidel.store.catalog.domain.StockMovementReason;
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
import org.springframework.data.domain.Pageable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface CatalogApi {

    Optional<VariantSnapshot> findVariantSnapshot(Long variantId);

    Map<Long, VariantSnapshot> findVariantSnapshots(Collection<Long> variantIds);

    void decreaseStockOrThrow(Long variantId, int quantity);

    void increaseStock(Long variantId, int quantity);

    void decreaseStockOrThrow(
            Long variantId,
            int quantity,
            StockMovementReason reason,
            String referenceCode,
            String actorType,
            Long actorUserId,
            String note
    );

    void increaseStock(
            Long variantId,
            int quantity,
            StockMovementReason reason,
            String referenceCode,
            String actorType,
            Long actorUserId,
            String note
    );

    List<CategoryResponse> listAdminCategories();

    CategoryResponse createCategory(UpsertCategoryRequest request);

    CategoryResponse updateCategory(Long categoryId, UpsertCategoryRequest request);

    PageResponse<ProductSummaryResponse> listAdminProducts(Pageable pageable);

    ProductDetailResponse createProduct(UpsertProductRequest request);

    ProductDetailResponse updateProduct(Long productId, UpsertProductRequest request);

    void softDeleteProduct(Long productId);

    ProductVariantResponse createVariant(Long productId, UpsertVariantRequest request);

    ProductVariantResponse updateVariant(Long variantId, UpsertVariantRequest request);

    ProductImageResponse addProductImage(Long productId, AddProductImageRequest request);

    ProductImageResponse updateProductImage(Long productId, Long imageId, UpdateProductImageRequest request);

    void deleteProductImage(Long productId, Long imageId);

    List<StockMovementResponse> listVariantStockMovements(Long variantId);

    default Optional<ProductDetailResponse> findPublicProductBySlug(String slug) {
        return Optional.empty();
    }
}
