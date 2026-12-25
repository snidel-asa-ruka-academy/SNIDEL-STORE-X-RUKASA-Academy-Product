package com.snidel.store.catalog.service;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.api.VariantSnapshot;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.catalog.domain.EditLabel;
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
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.CategoryRepository;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductListRow;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.restock.service.RestockSubscriptionService;
import com.snidel.store.shared.dto.PageMeta;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogService implements CatalogApi {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "basePrice", "name");

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final ProductImageRepository imageRepository;
    private final StockMovementService stockMovementService;
    private final Clock clock;
    private final ObjectProvider<RestockSubscriptionService> restockSubscriptionServiceProvider;

    @Transactional(readOnly = true)
    public List<CategoryResponse> listPublicCategories() {
        return categoryRepository.findByStatusOrderByDisplayOrderAscIdAsc(CatalogStatus.ACTIVE)
                .stream()
                .map(CategoryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductSummaryResponse> listPublicProducts(
            String q,
            String categorySlug,
            String editionCode,
            EditLabel editLabel,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String variantSize,
            int page,
            int size,
            String sort
    ) {
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new BadRequestException(
                    "INVALID_PRICE_RANGE",
                    "Giá tối đa phải lớn hơn hoặc bằng giá tối thiểu.",
                    "maxPrice"
            );
        }

        String qNormalized = normalizeBlank(q);
        String qPattern = qNormalized != null ? "%" + qNormalized.toLowerCase(Locale.ROOT) + "%" : null;
        String variantSizeNormalized = normalizeBlank(variantSize);
        if (variantSizeNormalized != null) {
            variantSizeNormalized = variantSizeNormalized.toUpperCase(Locale.ROOT);
        }
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 50),
                resolveSort(sort)
        );

        Page<ProductListRow> rows = productRepository.findPublicProducts(
                CatalogStatus.ACTIVE,
                qPattern,
                normalizeBlank(categorySlug),
                normalizeBlank(editionCode),
                editLabel,
                minPrice,
                maxPrice,
                variantSizeNormalized,
                pageable
        );
        return hydrateProductSummaries(rows);
    }

    @Transactional(readOnly = true)
    public ProductDetailResponse getPublicProductBySlug(String slug) {
        return findActivePublicProductBySlug(slug)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProductDetailResponse> findPublicProductBySlug(String slug) {
        return findActivePublicProductBySlug(slug);
    }

    private Optional<ProductDetailResponse> findActivePublicProductBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        Optional<Product> productOpt = productRepository.findBySlugAndStatusAndDeletedAtIsNull(slug, CatalogStatus.ACTIVE);
        if (productOpt.isEmpty()) {
            return Optional.empty();
        }
        Product product = productOpt.get();
        Optional<Category> categoryOpt = categoryRepository.findById(product.getCategoryId())
                .filter(c -> c.getStatus() == CatalogStatus.ACTIVE);
        if (categoryOpt.isEmpty()) {
            return Optional.empty();
        }
        Category category = categoryOpt.get();

        List<ProductVariantResponse> variants = variantRepository
                .findByProductIdAndStatusOrderByIdAsc(product.getId(), CatalogStatus.ACTIVE)
                .stream()
                .map(ProductVariantResponse::from)
                .toList();
        List<ProductImageResponse> images = imageRepository
                .findByProductIdOrderByDisplayOrderAscIdAsc(product.getId())
                .stream()
                .map(ProductImageResponse::from)
                .toList();

        return Optional.of(ProductDetailResponse.of(product, category, variants, images));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<VariantSnapshot> findVariantSnapshot(Long variantId) {
        return Optional.ofNullable(findVariantSnapshots(List.of(variantId)).get(variantId));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, VariantSnapshot> findVariantSnapshots(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            return Map.of();
        }
        List<ProductVariant> variants = variantRepository.findByIdIn(variantIds);
        if (variants.isEmpty()) {
            return Map.of();
        }

        Set<Long> productIds = variants.stream()
                .map(ProductVariant::getProductId)
                .collect(Collectors.toSet());
        Map<Long, Product> productsById = productRepository.findByIdIn(productIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, List<ProductImage>> imagesByProductId = imageRepository
                .findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(productIds)
                .stream()
                .collect(Collectors.groupingBy(ProductImage::getProductId));

        Map<Long, VariantSnapshot> result = new HashMap<>();
        for (ProductVariant variant : variants) {
            Product product = productsById.get(variant.getProductId());
            if (product == null) {
                continue;
            }
            boolean active = product.getDeletedAt() == null
                    && product.getStatus() == CatalogStatus.ACTIVE
                    && variant.getStatus() == CatalogStatus.ACTIVE;
            String imageUrl = resolveImageUrl(imagesByProductId.get(product.getId()), variant.getColorName());
            result.put(variant.getId(), new VariantSnapshot(
                    variant.getId(),
                    product.getId(),
                    product.getName(),
                    product.getSlug(),
                    variant.getSku(),
                    variant.getColorName(),
                    variant.getSize(),
                    imageUrl,
                    variant.getPrice(),
                    variant.getStock(),
                    active,
                    product.isPreorder(),
                    product.getPreorderReleaseAt(),
                    product.getPreorderDepositPercent()
            ));
        }
        return result;
    }

    @Override
    @Transactional
    public void decreaseStockOrThrow(Long variantId, int quantity) {
        int updated = variantRepository.decreaseStock(variantId, quantity);
        if (updated == 0) {
            throw new ConflictException("OUT_OF_STOCK", "Số lượng sản phẩm trong kho không đủ.", "quantity");
        }
    }

    @Override
    @Transactional
    public void increaseStock(Long variantId, int quantity) {
        if (quantity <= 0) {
            return;
        }
        variantRepository.increaseStock(variantId, quantity);
    }

    @Override
    @Transactional
    public void decreaseStockOrThrow(
            Long variantId,
            int quantity,
            StockMovementReason reason,
            String referenceCode,
            String actorType,
            Long actorUserId,
            String note
    ) {
        int beforeStock = variantRepository.findById(variantId)
                .orElseThrow(() -> new NotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể sản phẩm."))
                .getStock();
        decreaseStockOrThrow(variantId, quantity);
        stockMovementService.recordMovement(
                variantId, beforeStock, beforeStock - quantity, reason, referenceCode, actorType, actorUserId, note);
    }

    @Override
    @Transactional
    public void increaseStock(
            Long variantId,
            int quantity,
            StockMovementReason reason,
            String referenceCode,
            String actorType,
            Long actorUserId,
            String note
    ) {
        int beforeStock = variantRepository.findById(variantId)
                .orElseThrow(() -> new NotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể sản phẩm."))
                .getStock();
        increaseStock(variantId, quantity);
        stockMovementService.recordMovement(
                variantId, beforeStock, beforeStock + quantity, reason, referenceCode, actorType, actorUserId, note);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> listAdminCategories() {
        return categoryRepository.findAllByOrderByDisplayOrderAscIdAsc()
                .stream()
                .map(CategoryResponse::from)
                .toList();
    }

    @Override
    @Transactional
    public CategoryResponse createCategory(UpsertCategoryRequest request) {
        String slug = request.slug().trim();
        if (categoryRepository.existsBySlug(slug)) {
            throw new ConflictException("CATEGORY_SLUG_EXISTS", "Slug danh mục đã tồn tại.", "slug");
        }
        Category category = Category.builder()
                .name(request.name().trim())
                .slug(slug)
                .description(normalizeBlank(request.description()))
                .displayOrder(request.displayOrder() != null ? request.displayOrder() : 0)
                .status(request.status() != null ? request.status() : CatalogStatus.ACTIVE)
                .build();
        return CategoryResponse.from(categoryRepository.save(category));
    }

    @Override
    @Transactional
    public CategoryResponse updateCategory(Long categoryId, UpsertCategoryRequest request) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new NotFoundException("CATEGORY_NOT_FOUND", "Không tìm thấy danh mục."));
        String slug = request.slug().trim();
        if (categoryRepository.existsBySlugAndIdNot(slug, categoryId)) {
            throw new ConflictException("CATEGORY_SLUG_EXISTS", "Slug danh mục đã tồn tại.", "slug");
        }
        category.setName(request.name().trim());
        category.setSlug(slug);
        category.setDescription(normalizeBlank(request.description()));
        if (request.displayOrder() != null) {
            category.setDisplayOrder(request.displayOrder());
        }
        if (request.status() != null) {
            category.setStatus(request.status());
        }
        return CategoryResponse.from(categoryRepository.save(category));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductSummaryResponse> listAdminProducts(Pageable pageable) {
        Page<ProductListRow> rows = productRepository.findAdminProducts(pageable);
        return hydrateProductSummaries(rows);
    }

    @Override
    @Transactional
    public ProductDetailResponse createProduct(UpsertProductRequest request) {
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new NotFoundException("CATEGORY_NOT_FOUND", "Không tìm thấy danh mục."));
        String slug = request.slug().trim();
        if (productRepository.existsBySlug(slug)) {
            throw new ConflictException("PRODUCT_SLUG_EXISTS", "Slug sản phẩm đã tồn tại.", "slug");
        }

        Product product = Product.builder()
                .categoryId(category.getId())
                .name(request.name().trim())
                .slug(slug)
                .editionCode(normalizeBlank(request.editionCode()))
                .editLabel(request.editLabel())
                .description(normalizeBlank(request.description()))
                .stylingNote(normalizeBlank(request.stylingNote()))
                .basePrice(request.basePrice())
                .status(request.status() != null ? request.status() : CatalogStatus.ACTIVE)
                .isPreorder(Boolean.TRUE.equals(request.isPreorder()))
                .preorderReleaseAt(request.preorderReleaseAt())
                .preorderDepositPercent(request.preorderDepositPercent())
                .build();

        Product saved = productRepository.save(product);
        return ProductDetailResponse.of(saved, category, List.of(), List.of());
    }

    @Override
    @Transactional
    public ProductDetailResponse updateProduct(Long productId, UpsertProductRequest request) {
        Product product = productRepository.findByIdAndDeletedAtIsNull(productId)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new NotFoundException("CATEGORY_NOT_FOUND", "Không tìm thấy danh mục."));
        String slug = request.slug().trim();
        if (productRepository.existsBySlugAndIdNot(slug, productId)) {
            throw new ConflictException("PRODUCT_SLUG_EXISTS", "Slug sản phẩm đã tồn tại.", "slug");
        }

        product.setCategoryId(category.getId());
        product.setName(request.name().trim());
        product.setSlug(slug);
        product.setEditionCode(normalizeBlank(request.editionCode()));
        product.setEditLabel(request.editLabel());
        product.setDescription(normalizeBlank(request.description()));
        product.setStylingNote(normalizeBlank(request.stylingNote()));
        product.setBasePrice(request.basePrice());
        if (request.status() != null) {
            product.setStatus(request.status());
        }
        if (request.isPreorder() != null) {
            product.setPreorder(Boolean.TRUE.equals(request.isPreorder()));
        }
        product.setPreorderReleaseAt(request.preorderReleaseAt());
        product.setPreorderDepositPercent(request.preorderDepositPercent());

        Product saved = productRepository.save(product);
        List<ProductVariantResponse> variants = variantRepository.findByProductIdOrderByIdAsc(productId)
                .stream()
                .map(ProductVariantResponse::from)
                .toList();
        List<ProductImageResponse> images = imageRepository.findByProductIdOrderByDisplayOrderAscIdAsc(productId)
                .stream()
                .map(ProductImageResponse::from)
                .toList();
        return ProductDetailResponse.of(saved, category, variants, images);
    }

    @Override
    @Transactional
    public void softDeleteProduct(Long productId) {
        Product product = productRepository.findByIdAndDeletedAtIsNull(productId)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
        product.setDeletedAt(Instant.now(clock));
        product.setStatus(CatalogStatus.HIDDEN);
        product.setSlug(buildDeletedSlug(product.getSlug(), product.getId()));
        productRepository.save(product);
    }

    @Override
    @Transactional
    public ProductVariantResponse createVariant(Long productId, UpsertVariantRequest request) {
        Product product = productRepository.findByIdAndDeletedAtIsNull(productId)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
        validateCompareAtPrice(request.price(), request.compareAtPrice());

        String sku = request.sku().trim();
        if (variantRepository.existsBySku(sku)) {
            throw new ConflictException("VARIANT_SKU_EXISTS", "Mã SKU đã tồn tại.", "sku");
        }
        String colorName = request.colorName().trim();
        String size = request.size().trim();
        if (variantRepository.existsByProductIdAndColorNameAndSize(productId, colorName, size)) {
            throw new ConflictException("VARIANT_ALREADY_EXISTS", "Biến thể màu và kích cỡ này đã tồn tại.", "size");
        }

        ProductVariant variant = ProductVariant.builder()
                .productId(productId)
                .sku(sku)
                .colorName(colorName)
                .colorHex(normalizeBlank(request.colorHex()))
                .size(size)
                .price(request.price())
                .compareAtPrice(request.compareAtPrice())
                .stock(request.stock())
                .status(request.status() != null ? request.status() : CatalogStatus.ACTIVE)
                .build();

        ProductVariant saved = variantRepository.save(variant);
        syncProductBasePrice(product);
        return ProductVariantResponse.from(saved);
    }

    @Override
    @Transactional
    public ProductVariantResponse updateVariant(Long variantId, UpsertVariantRequest request) {
        ProductVariant variant = variantRepository.findById(variantId)
                .orElseThrow(() -> new NotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể sản phẩm."));
        Product product = productRepository.findByIdAndDeletedAtIsNull(variant.getProductId())
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
        validateCompareAtPrice(request.price(), request.compareAtPrice());

        String sku = request.sku().trim();
        if (variantRepository.existsBySkuAndIdNot(sku, variantId)) {
            throw new ConflictException("VARIANT_SKU_EXISTS", "Mã SKU đã tồn tại.", "sku");
        }
        String colorName = request.colorName().trim();
        String size = request.size().trim();
        if (variantRepository.existsByProductIdAndColorNameAndSizeAndIdNot(product.getId(), colorName, size, variantId)) {
            throw new ConflictException("VARIANT_ALREADY_EXISTS", "Biến thể màu và kích cỡ này đã tồn tại.", "size");
        }

        variant.setSku(sku);
        variant.setColorName(colorName);
        variant.setColorHex(normalizeBlank(request.colorHex()));
        variant.setSize(size);
        variant.setPrice(request.price());
        variant.setCompareAtPrice(request.compareAtPrice());
        int previousStock = variant.getStock();
        variant.setStock(request.stock());
        if (request.status() != null) {
            variant.setStatus(request.status());
        }

        ProductVariant saved = variantRepository.save(variant);
        syncProductBasePrice(product);
        if (previousStock != saved.getStock()) {
            stockMovementService.recordAdminAdjustment(saved.getId(), previousStock, saved.getStock());
        }
        if (previousStock == 0 && saved.getStock() > 0) {
            notifyRestockAfterCommit(saved.getId());
        }
        return ProductVariantResponse.from(saved);
    }

    @Override
    @Transactional
    public ProductImageResponse addProductImage(Long productId, AddProductImageRequest request) {
        productRepository.findByIdAndDeletedAtIsNull(productId)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));

        boolean primary = Boolean.TRUE.equals(request.isPrimary());
        if (primary) {
            imageRepository.clearPrimaryForProduct(productId);
        }

        ProductImage image = ProductImage.builder()
                .productId(productId)
                .colorName(normalizeBlank(request.colorName()))
                .imageUrl(request.imageUrl().trim())
                .altText(normalizeBlank(request.altText()))
                .isPrimary(primary)
                .displayOrder(request.displayOrder() != null ? request.displayOrder() : 0)
                .build();

        return ProductImageResponse.from(imageRepository.save(image));
    }

    @Override
    @Transactional
    public ProductImageResponse updateProductImage(Long productId, Long imageId, UpdateProductImageRequest request) {
        ProductImage image = imageRepository.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new NotFoundException("IMAGE_NOT_FOUND", "Không tìm thấy hình ảnh của sản phẩm."));

        if (request.colorName() != null) {
            image.setColorName(normalizeBlank(request.colorName()));
        }
        if (request.altText() != null) {
            image.setAltText(normalizeBlank(request.altText()));
        }
        if (request.displayOrder() != null) {
            image.setDisplayOrder(request.displayOrder());
        }
        if (Boolean.TRUE.equals(request.isPrimary())) {
            imageRepository.clearPrimaryForProduct(productId);
            image.setPrimary(true);
        } else if (Boolean.FALSE.equals(request.isPrimary())) {
            image.setPrimary(false);
        }

        return ProductImageResponse.from(imageRepository.save(image));
    }

    @Override
    @Transactional
    public void deleteProductImage(Long productId, Long imageId) {
        ProductImage image = imageRepository.findByIdAndProductId(imageId, productId)
                .orElseThrow(() -> new NotFoundException("IMAGE_NOT_FOUND", "Không tìm thấy hình ảnh của sản phẩm."));
        imageRepository.delete(image);
    }

    @Override
    @Transactional(readOnly = true)
    public List<StockMovementResponse> listVariantStockMovements(Long variantId) {
        return stockMovementService.listRecentByVariant(variantId);
    }

    private PageResponse<ProductSummaryResponse> hydrateProductSummaries(Page<ProductListRow> pageData) {
        if (pageData.isEmpty()) {
            return new PageResponse<>(List.of(), PageMeta.from(pageData));
        }

        List<Long> productIds = pageData.getContent().stream().map(ProductListRow::id).toList();
        Map<Long, Integer> totalStockByProductId = new HashMap<>();
        for (Object[] stockRow : variantRepository.sumStockByProductIds(productIds, CatalogStatus.ACTIVE)) {
            if (stockRow == null || stockRow.length < 2 || stockRow[0] == null) {
                continue;
            }
            Long productId = ((Number) stockRow[0]).longValue();
            int stock = stockRow[1] instanceof Number number ? number.intValue() : 0;
            totalStockByProductId.put(productId, stock);
        }
        Map<Long, String> primaryImageByProductId = new HashMap<>();
        Map<Long, String> secondaryImageByProductId = new HashMap<>();
        for (ProductImage image : imageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(productIds)) {
            Long productId = image.getProductId();
            String primary = primaryImageByProductId.get(productId);
            if (primary == null) {
                primaryImageByProductId.put(productId, image.getImageUrl());
            } else if (!primary.equals(image.getImageUrl())) {
                secondaryImageByProductId.putIfAbsent(productId, image.getImageUrl());
            }
        }

        List<ProductSummaryResponse> items = pageData.getContent().stream()
                .map(row -> {
                    int totalStock = totalStockByProductId.getOrDefault(row.id(), 0);
                    return new ProductSummaryResponse(
                            row.id(),
                            row.name(),
                            row.slug(),
                            row.categoryName(),
                            row.editionCode(),
                            row.editLabel(),
                            row.basePrice(),
                            primaryImageByProductId.get(row.id()),
                            totalStock > 0,
                            totalStock,
                            row.status(),
                            secondaryImageByProductId.get(row.id()),
                            row.isPreorder(),
                            row.preorderReleaseAt(),
                            row.preorderDepositPercent()
                    );
                })
                .toList();

        return new PageResponse<>(items, PageMeta.from(pageData));
    }

    private void notifyRestockAfterCommit(Long variantId) {
        if (restockSubscriptionServiceProvider == null) {
            return;
        }
        RestockSubscriptionService restockService = restockSubscriptionServiceProvider.getIfAvailable();
        if (restockService == null) {
            return;
        }
        Runnable notify = () -> {
            try {
                restockService.notifyWaitingForVariant(variantId);
            } catch (RuntimeException ex) {
                log.warn("Không thể thông báo restock cho variant {}: {}", variantId, ex.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notify.run();
                }
            });
        } else {
            notify.run();
        }
    }

    private void syncProductBasePrice(Product product) {
        variantRepository.findMinActivePrice(product.getId(), CatalogStatus.ACTIVE)
                .ifPresent(minPrice -> {
                    product.setBasePrice(minPrice);
                    productRepository.save(product);
                });
    }

    private static void validateCompareAtPrice(BigDecimal price, BigDecimal compareAtPrice) {
        if (compareAtPrice != null && compareAtPrice.compareTo(price) < 0) {
            throw new BadRequestException(
                    "INVALID_COMPARE_PRICE",
                    "Giá gốc niêm yết phải lớn hơn hoặc bằng giá bán.",
                    "compareAtPrice"
            );
        }
    }

    private static String resolveImageUrl(List<ProductImage> images, String colorName) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        if (colorName != null) {
            for (ProductImage image : images) {
                if (colorName.equalsIgnoreCase(image.getColorName())) {
                    return image.getImageUrl();
                }
            }
        }
        return images.get(0).getImageUrl();
    }

    private static Sort resolveSort(String sortParam) {
        Sort defaultSort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        if (sortParam == null || sortParam.isBlank()) {
            return defaultSort;
        }
        String[] parts = sortParam.split(",", 2);
        String field = parts[0].trim();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            return defaultSort;
        }
        Sort.Direction direction = parts.length > 1 && "asc".equalsIgnoreCase(parts[1].trim())
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        return Sort.by(new Sort.Order(direction, field), new Sort.Order(direction, "id"));
    }

    private static String buildDeletedSlug(String slug, Long productId) {
        String suffix = "__deleted_" + productId;
        int maxBase = 220 - suffix.length();
        String base = slug.length() > maxBase ? slug.substring(0, maxBase) : slug;
        return base + suffix;
    }

    private static String normalizeBlank(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
