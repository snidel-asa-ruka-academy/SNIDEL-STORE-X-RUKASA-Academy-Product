package com.snidel.store.catalog.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.domain.EditLabel;
import com.snidel.store.catalog.dto.request.AddProductImageRequest;
import com.snidel.store.catalog.dto.request.UpdateProductImageRequest;
import com.snidel.store.catalog.dto.request.UpsertVariantRequest;
import com.snidel.store.catalog.dto.response.ProductDetailResponse;
import com.snidel.store.catalog.dto.response.ProductSummaryResponse;
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.CategoryRepository;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductListRow;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.shared.dto.PageResponse;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogServiceTest {

    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductVariantRepository variantRepository;
    @Mock
    private ProductImageRepository imageRepository;
    @Mock
    private StockMovementService stockMovementService;

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-12-21T00:00:00Z"), ZoneOffset.UTC);

    @InjectMocks
    private CatalogService catalogService;

    @Test
    void listPublicProducts_resolveSort_appendsIdTieBreakerForDefaultAscAndInvalidSorts() {
        when(productRepository.findPublicProducts(eq(CatalogStatus.ACTIVE), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Page.empty(PageRequest.of(0, 24)));

        catalogService.listPublicProducts(null, null, null, null, null, null, null, 0, 24, null);
        catalogService.listPublicProducts(null, null, null, null, null, null, null, 0, 24, "basePrice,asc");
        catalogService.listPublicProducts(null, null, null, null, null, null, null, 0, 24, "bogus,asc");
        catalogService.listPublicProducts(null, null, null, null, null, null, null, 0, 24, "   ");

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepository, times(4)).findPublicProducts(
                eq(CatalogStatus.ACTIVE), any(), any(), any(), any(), any(), any(), any(), captor.capture()
        );
        List<Pageable> pageables = captor.getAllValues();
        assertThat(pageables.get(0).getSort()).containsExactly(
                Sort.Order.desc("createdAt"), Sort.Order.desc("id")
        );
        assertThat(pageables.get(1).getSort()).containsExactly(
                new Sort.Order(Sort.Direction.ASC, "basePrice"), new Sort.Order(Sort.Direction.ASC, "id")
        );
        assertThat(pageables.get(2).getSort()).containsExactly(
                Sort.Order.desc("createdAt"), Sort.Order.desc("id")
        );
        assertThat(pageables.get(3).getSort()).containsExactly(
                Sort.Order.desc("createdAt"), Sort.Order.desc("id")
        );
    }

    @Test
    void listPublicProducts_hydratesImageAndStockInBatch_withoutNPlusOne() {
        ProductListRow row1 = new ProductListRow(
                1L, "Napoleon Jacket", "napoleon-gobelin-duo", "Outerwear",
                "1023", EditLabel.DUO_EDIT, BigDecimal.valueOf(3490000), CatalogStatus.ACTIVE
        );
        ProductListRow row2 = new ProductListRow(
                2L, "Ribbon Dress", "ribbon-tweed", "Dresses",
                "1023", EditLabel.ASA_EDIT, BigDecimal.valueOf(2890000), CatalogStatus.ACTIVE
        );
        Page<ProductListRow> page = new PageImpl<>(List.of(row1, row2), PageRequest.of(0, 12), 2);
        when(productRepository.findPublicProducts(eq(CatalogStatus.ACTIVE), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(page);
        when(variantRepository.sumStockByProductIds(List.of(1L, 2L), CatalogStatus.ACTIVE))
                .thenReturn(List.<Object[]>of(new Object[]{1L, 7L}));

        ProductImage img1 = ProductImage.builder().productId(1L).imageUrl("https://cdn/1.jpg").isPrimary(true).build();
        when(imageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(1L, 2L)))
                .thenReturn(List.of(img1));

        PageResponse<ProductSummaryResponse> result = catalogService.listPublicProducts(
                "napoleon", "outerwear", "1023", EditLabel.DUO_EDIT,
                BigDecimal.valueOf(1000000), BigDecimal.valueOf(5000000), null, 0, 12, "basePrice,asc"
        );

        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).primaryImageUrl()).isEqualTo("https://cdn/1.jpg");
        assertThat(result.items().get(0).inStock()).isTrue();
        assertThat(result.items().get(0).totalStock()).isEqualTo(7);
        assertThat(result.items().get(1).primaryImageUrl()).isNull();
        assertThat(result.items().get(1).inStock()).isFalse();
        assertThat(result.items().get(1).totalStock()).isZero();
        assertThat(result.meta().totalElements()).isEqualTo(2);
    }

    @Test
    void listPublicProducts_emptyPage_skipsBatchHydrationQueries() {
        when(productRepository.findPublicProducts(eq(CatalogStatus.ACTIVE), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Page.empty(PageRequest.of(0, 12)));

        PageResponse<ProductSummaryResponse> result = catalogService.listPublicProducts(
                null, null, null, null, null, null, null, 0, 12, null
        );

        assertThat(result.items()).isEmpty();
        verifyNoInteractions(variantRepository, imageRepository);
    }

    @Test
    void listPublicProducts_variantSizeNormalizedAndPassedToRepository() {
        when(productRepository.findPublicProducts(eq(CatalogStatus.ACTIVE), any(), any(), any(), any(), any(), any(), eq("S"), any()))
                .thenReturn(Page.empty(PageRequest.of(0, 12)));

        catalogService.listPublicProducts(
                null, null, null, null, null, null, " s ", 0, 12, null
        );

        verify(productRepository).findPublicProducts(
                eq(CatalogStatus.ACTIVE), any(), any(), any(), any(), any(), any(), eq("S"), any()
        );
    }

    @Test
    void listPublicProducts_blankVariantSize_ignored() {
        when(productRepository.findPublicProducts(eq(CatalogStatus.ACTIVE), any(), any(), any(), any(), any(), any(), eq(null), any()))
                .thenReturn(Page.empty(PageRequest.of(0, 12)));

        catalogService.listPublicProducts(
                null, null, null, null, null, null, "   ", 0, 12, null
        );

        verify(productRepository).findPublicProducts(
                eq(CatalogStatus.ACTIVE), any(), any(), any(), any(), any(), any(), eq(null), any()
        );
    }

    @Test
    void listPublicProducts_minPriceGreaterThanMaxPrice_throwsBadRequest() {
        assertThatThrownBy(() -> catalogService.listPublicProducts(
                null, null, null, null,
                BigDecimal.valueOf(3000000), BigDecimal.valueOf(1000000), null, 0, 12, null
        )).isInstanceOf(BadRequestException.class);
    }

    @Test
    void getPublicProductBySlug_missingOrHiddenCategory_throwsNotFound() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("missing", CatalogStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> catalogService.getPublicProductBySlug("missing"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getPublicProductBySlug_activeProduct_returnsVariantsAndImages() {
        Product product = Product.builder()
                .categoryId(5L)
                .name("Napoleon Jacket")
                .slug("napoleon-gobelin-duo")
                .basePrice(BigDecimal.valueOf(3490000))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(1L);
        Category category = Category.builder().name("Outerwear").slug("outerwear").status(CatalogStatus.ACTIVE).build();
        category.setId(5L);
        ProductVariant variant = ProductVariant.builder()
                .productId(1L).sku("SKU-1").colorName("Ivory").size("FREE")
                .price(BigDecimal.valueOf(3490000)).stock(5).status(CatalogStatus.ACTIVE)
                .build();
        variant.setId(10L);
        ProductImage image = ProductImage.builder()
                .productId(1L).colorName("Ivory").imageUrl("https://cdn/1.jpg").isPrimary(true).displayOrder(1)
                .build();
        image.setId(20L);

        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("napoleon-gobelin-duo", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(product));
        when(categoryRepository.findById(5L)).thenReturn(Optional.of(category));
        when(variantRepository.findByProductIdAndStatusOrderByIdAsc(1L, CatalogStatus.ACTIVE))
                .thenReturn(List.of(variant));
        when(imageRepository.findByProductIdOrderByDisplayOrderAscIdAsc(1L))
                .thenReturn(List.of(image));

        ProductDetailResponse detail = catalogService.getPublicProductBySlug("napoleon-gobelin-duo");

        assertThat(detail.slug()).isEqualTo("napoleon-gobelin-duo");
        assertThat(detail.variants()).hasSize(1);
        assertThat(detail.images()).hasSize(1);
    }

    @Test
    void decreaseStockOrThrow_whenAtomicUpdateReturnsZero_throwsConflict() {
        when(variantRepository.decreaseStock(10L, 3)).thenReturn(0);

        assertThatThrownBy(() -> catalogService.decreaseStockOrThrow(10L, 3))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void softDeleteProduct_setsDeletedAtHiddenAndRenamesSlug() {
        Product product = Product.builder()
                .categoryId(1L).name("Item").slug("my-item").basePrice(BigDecimal.TEN).status(CatalogStatus.ACTIVE)
                .build();
        product.setId(42L);
        when(productRepository.findByIdAndDeletedAtIsNull(42L)).thenReturn(Optional.of(product));

        catalogService.softDeleteProduct(42L);

        assertThat(product.getDeletedAt()).isEqualTo(Instant.parse("2026-12-21T00:00:00Z"));
        assertThat(product.getStatus()).isEqualTo(CatalogStatus.HIDDEN);
        assertThat(product.getSlug()).isEqualTo("my-item__deleted_42");
        verify(productRepository).save(product);
    }

    @Test
    void createVariant_compareAtPriceLowerThanPrice_throwsBadRequest() {
        Product product = Product.builder()
                .categoryId(1L).name("Item").slug("item").basePrice(BigDecimal.valueOf(2000000)).status(CatalogStatus.ACTIVE)
                .build();
        product.setId(1L);
        when(productRepository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(product));

        UpsertVariantRequest badRequest = new UpsertVariantRequest(
                "SKU-1", "Ivory", "#FAF7F2", "S",
                BigDecimal.valueOf(2000000), BigDecimal.valueOf(1500000), 5, CatalogStatus.ACTIVE
        );

        assertThatThrownBy(() -> catalogService.createVariant(1L, badRequest))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createVariant_valid_recalculatesProductBasePrice() {
        Product product = Product.builder()
                .categoryId(1L).name("Item").slug("item").basePrice(BigDecimal.valueOf(2500000)).status(CatalogStatus.ACTIVE)
                .build();
        product.setId(1L);
        when(productRepository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(product));
        when(variantRepository.existsBySku("SKU-2")).thenReturn(false);
        when(variantRepository.existsByProductIdAndColorNameAndSize(1L, "Ivory", "S")).thenReturn(false);
        when(variantRepository.save(any(ProductVariant.class))).thenAnswer(inv -> {
            ProductVariant v = inv.getArgument(0);
            v.setId(11L);
            return v;
        });
        when(variantRepository.findMinActivePrice(1L, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(BigDecimal.valueOf(1990000)));

        catalogService.createVariant(1L, new UpsertVariantRequest(
                "SKU-2", "Ivory", "#FAF7F2", "S",
                BigDecimal.valueOf(1990000), BigDecimal.valueOf(2500000), 4, CatalogStatus.ACTIVE
        ));

        assertThat(product.getBasePrice()).isEqualByComparingTo("1990000");
        verify(productRepository).save(product);
    }

    @Test
    void addProductImage_whenPrimaryTrue_clearsPreviousPrimary() {
        Product product = Product.builder()
                .categoryId(1L).name("Item").slug("item").basePrice(BigDecimal.TEN).status(CatalogStatus.ACTIVE)
                .build();
        product.setId(1L);
        when(productRepository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(product));
        when(imageRepository.save(any(ProductImage.class))).thenAnswer(inv -> {
            ProductImage img = inv.getArgument(0);
            img.setId(30L);
            return img;
        });

        catalogService.addProductImage(1L, new AddProductImageRequest(
                "Ivory", "https://cdn/img.jpg", "Alt", true, 1
        ));

        verify(imageRepository).clearPrimaryForProduct(1L);
    }

    @Test
    void updateVariant_whenStockChanges_recordsAdminAdjustmentMovement() {
        Product product = Product.builder()
                .categoryId(1L).name("Item").slug("item").basePrice(BigDecimal.TEN).status(CatalogStatus.ACTIVE)
                .build();
        product.setId(1L);
        ProductVariant variant = ProductVariant.builder()
                .productId(1L).sku("SKU-1").colorName("Ivory").size("S")
                .price(BigDecimal.TEN).stock(5).status(CatalogStatus.ACTIVE)
                .build();
        variant.setId(10L);

        when(variantRepository.findById(10L)).thenReturn(Optional.of(variant));
        when(productRepository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(product));
        when(variantRepository.existsBySkuAndIdNot("SKU-1", 10L)).thenReturn(false);
        when(variantRepository.existsByProductIdAndColorNameAndSizeAndIdNot(1L, "Ivory", "S", 10L)).thenReturn(false);
        when(variantRepository.save(any(ProductVariant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(variantRepository.findMinActivePrice(1L, CatalogStatus.ACTIVE)).thenReturn(Optional.empty());

        catalogService.updateVariant(10L, new UpsertVariantRequest(
                "SKU-1", "Ivory", "#FAF7F2", "S",
                BigDecimal.TEN, null, 8, CatalogStatus.ACTIVE
        ));

        verify(stockMovementService).recordAdminAdjustment(10L, 5, 8);
    }

    @Test
    void updateVariant_whenStockUnchanged_doesNotRecordMovement() {
        Product product = Product.builder()
                .categoryId(1L).name("Item").slug("item").basePrice(BigDecimal.TEN).status(CatalogStatus.ACTIVE)
                .build();
        product.setId(1L);
        ProductVariant variant = ProductVariant.builder()
                .productId(1L).sku("SKU-1").colorName("Ivory").size("S")
                .price(BigDecimal.TEN).stock(5).status(CatalogStatus.ACTIVE)
                .build();
        variant.setId(10L);

        when(variantRepository.findById(10L)).thenReturn(Optional.of(variant));
        when(productRepository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(product));
        when(variantRepository.existsBySkuAndIdNot("SKU-1", 10L)).thenReturn(false);
        when(variantRepository.existsByProductIdAndColorNameAndSizeAndIdNot(1L, "Ivory", "S", 10L)).thenReturn(false);
        when(variantRepository.save(any(ProductVariant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(variantRepository.findMinActivePrice(1L, CatalogStatus.ACTIVE)).thenReturn(Optional.empty());

        catalogService.updateVariant(10L, new UpsertVariantRequest(
                "SKU-1", "Ivory", "#FAF7F2", "S",
                BigDecimal.TEN, null, 5, CatalogStatus.ACTIVE
        ));

        verifyNoInteractions(stockMovementService);
    }

    @Test
    void updateProductImage_whenPrimaryTrue_clearsSiblingsAndSetsPrimary() {
        ProductImage image = ProductImage.builder()
                .productId(1L).colorName("Ivory").imageUrl("https://cdn/1.jpg").altText("Old")
                .isPrimary(false).displayOrder(2)
                .build();
        image.setId(20L);
        when(imageRepository.findByIdAndProductId(20L, 1L)).thenReturn(Optional.of(image));
        when(imageRepository.save(any(ProductImage.class))).thenAnswer(inv -> inv.getArgument(0));

        catalogService.updateProductImage(1L, 20L, new UpdateProductImageRequest(
                "Beige", "New alt", 5, true
        ));

        verify(imageRepository).clearPrimaryForProduct(1L);
        verify(imageRepository).save(image);
        assertThat(image.isPrimary()).isTrue();
        assertThat(image.getColorName()).isEqualTo("Beige");
        assertThat(image.getAltText()).isEqualTo("New alt");
        assertThat(image.getDisplayOrder()).isEqualTo(5);
    }

    @Test
    void updateProductImage_whenImageNotInProduct_throwsNotFound() {
        when(imageRepository.findByIdAndProductId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> catalogService.updateProductImage(
                1L, 99L, new UpdateProductImageRequest(null, null, null, true)
        )).isInstanceOf(NotFoundException.class);

        verify(imageRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void deleteProductImage_whenImageNotInProduct_throwsNotFound() {
        when(imageRepository.findByIdAndProductId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> catalogService.deleteProductImage(1L, 99L))
                .isInstanceOf(NotFoundException.class);

        verify(imageRepository, org.mockito.Mockito.never()).delete(any());
    }
}
