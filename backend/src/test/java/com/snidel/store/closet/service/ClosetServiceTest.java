package com.snidel.store.closet.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.CategoryRepository;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.closet.dto.request.CreateClosetItemRequest;
import com.snidel.store.closet.dto.response.ClosetItemResponse;
import com.snidel.store.closet.dto.response.ClosetMatchResponse;
import com.snidel.store.closet.dto.response.ClosetOverviewResponse;
import com.snidel.store.closet.entity.ClosetItem;
import com.snidel.store.closet.repository.ClosetItemRepository;
import com.snidel.store.closet.repository.ClosetPurchaseRepository;
import com.snidel.store.closet.repository.ClosetPurchaseRow;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClosetServiceTest {

    private static final String FIREBASE_UID = "fire-uid-1";
    private static final long USER_ID = 7L;
    private static final Instant PURCHASED_AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant CREATED_AT = Instant.parse("2026-12-02T09:30:00Z");

    @Mock
    private ClosetItemRepository closetItemRepository;
    @Mock
    private ClosetPurchaseRepository closetPurchaseRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private IdentityApi identityApi;

    @InjectMocks
    private ClosetService service;

    private static AuthenticatedUser user() {
        return new AuthenticatedUser(USER_ID, FIREBASE_UID, "an@example.com", "Nguyen An",
                "CUSTOMER", false);
    }

    private static Category category(long id, String slug, String name) {
        Category category = Category.builder()
                .name(name)
                .slug(slug)
                .displayOrder(1)
                .status(CatalogStatus.ACTIVE)
                .build();
        category.setId(id);
        return category;
    }

    private static Product product(long id, long categoryId, String slug, String name,
                                   String editionCode) {
        Product product = Product.builder()
                .categoryId(categoryId)
                .name(name)
                .slug(slug)
                .editionCode(editionCode)
                .basePrice(new BigDecimal("2890000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(id);
        return product;
    }

    private static ProductVariant variant(long productId, String colorName) {
        return ProductVariant.builder()
                .productId(productId)
                .sku("SKU-" + productId + "-" + colorName)
                .colorName(colorName)
                .size("M")
                .price(new BigDecimal("2890000"))
                .stock(5)
                .status(CatalogStatus.ACTIVE)
                .build();
    }

    private static ClosetItem customItem(long id, String name, String category, String color) {
        ClosetItem item = ClosetItem.builder()
                .userId(USER_ID)
                .name(name)
                .category(category)
                .colorName(color)
                .notes("Mua ở showroom")
                .imageUrl("https://cdn.example.com/item.jpg")
                .build();
        item.setId(id);
        item.setCreatedAt(CREATED_AT);
        return item;
    }

    @Test
    void getOverview_dedupesPurchasesByLatestProductAndIncludesCustomItems() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(closetPurchaseRepository.findCompletedPurchaseRows(USER_ID)).thenReturn(List.of(
                new ClosetPurchaseRow(10L, "Blush Shaggy Cardigan & Floral Lace Slip",
                        "Blush", "S", "https://cdn.example.com/p10.jpg", "ORD-2", PURCHASED_AT),
                new ClosetPurchaseRow(10L, "Blush Shaggy Cardigan & Floral Lace Slip",
                        "Blush", "M", "https://cdn.example.com/p10-old.jpg", "ORD-1",
                        PURCHASED_AT.minusSeconds(3600)),
                new ClosetPurchaseRow(20L, "Belted Wool Maxi Trench Coat",
                        "Taupe", "M", null, "ORD-3", PURCHASED_AT.plusSeconds(60))
        ));
        Product cardigan = product(10L, 2L, "blush-shaggy-cardigan-slip",
                "Blush Shaggy Cardigan & Floral Lace Slip", "1023");
        Product trench = product(20L, 1L, "belted-wool-maxi-trench",
                "Belted Wool Maxi Trench Coat", "1023");
        when(productRepository.findByIdIn(List.of(10L, 20L))).thenReturn(List.of(cardigan, trench));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(
                List.of(10L, 20L))).thenReturn(List.of(
                ProductImage.builder()
                        .productId(20L)
                        .imageUrl("https://cdn.example.com/p20-primary.jpg")
                        .isPrimary(true)
                        .displayOrder(0)
                        .build()
        ));
        when(closetItemRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of(customItem(1L, "Cardigan len", "knitwear", "Ivory")));

        ClosetOverviewResponse overview = service.getOverview(FIREBASE_UID);

        assertThat(overview.purchasedItems()).hasSize(2);
        assertThat(overview.purchasedItems().get(0).productId()).isEqualTo(10L);
        assertThat(overview.purchasedItems().get(0).productSlug())
                .isEqualTo("blush-shaggy-cardigan-slip");
        assertThat(overview.purchasedItems().get(0).size()).isEqualTo("S");
        assertThat(overview.purchasedItems().get(0).orderCode()).isEqualTo("ORD-2");
        assertThat(overview.purchasedItems().get(0).imageUrl())
                .isEqualTo("https://cdn.example.com/p10.jpg");
        assertThat(overview.purchasedItems().get(1).productId()).isEqualTo(20L);
        assertThat(overview.purchasedItems().get(1).imageUrl())
                .isEqualTo("https://cdn.example.com/p20-primary.jpg");
        assertThat(overview.customItems()).hasSize(1);
        assertThat(overview.customItems().get(0).name()).isEqualTo("Cardigan len");
        assertThat(overview.customItems().get(0).createdAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void addCustomItem_trimsFieldsAndSaves() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(closetItemRepository.save(any(ClosetItem.class))).thenAnswer(invocation -> {
            ClosetItem item = invocation.getArgument(0);
            item.setId(5L);
            item.setCreatedAt(CREATED_AT);
            return item;
        });

        ClosetItemResponse response = service.addCustomItem(FIREBASE_UID,
                new CreateClosetItemRequest(
                        "  Áo blazer dạ  ",
                        " outerwear ",
                        "  Noir ",
                        "   ",
                        " https://cdn.example.com/blazer.jpg "
                ));

        ArgumentCaptor<ClosetItem> captor = ArgumentCaptor.forClass(ClosetItem.class);
        verify(closetItemRepository).save(captor.capture());
        ClosetItem saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getName()).isEqualTo("Áo blazer dạ");
        assertThat(saved.getCategory()).isEqualTo("outerwear");
        assertThat(saved.getColorName()).isEqualTo("Noir");
        assertThat(saved.getNotes()).isNull();
        assertThat(saved.getImageUrl()).isEqualTo("https://cdn.example.com/blazer.jpg");
        assertThat(response.id()).isEqualTo(5L);
        assertThat(response.name()).isEqualTo("Áo blazer dạ");
    }

    @Test
    void addCustomItem_rejectsNonHttpsImageUrl() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());

        assertThatThrownBy(() -> service.addCustomItem(FIREBASE_UID,
                new CreateClosetItemRequest(
                        "Cardigan len",
                        "knitwear",
                        "Ivory",
                        null,
                        "http://cdn.example.com/item.jpg"
                )))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("https://")
                .satisfies(ex -> {
                    BadRequestException badRequest = (BadRequestException) ex;
                    assertThat(badRequest.getCode()).isEqualTo("INVALID_IMAGE_URL");
                    assertThat(badRequest.getField()).isEqualTo("imageUrl");
                });
        verify(closetItemRepository, never()).save(any(ClosetItem.class));
    }

    @Test
    void deleteCustomItem_ownerDeletesItem() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        ClosetItem item = customItem(9L, "Chân váy xếp ly", "skirts", "Noir");
        when(closetItemRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.of(item));

        service.deleteCustomItem(FIREBASE_UID, 9L);

        verify(closetItemRepository).delete(item);
    }

    @Test
    void deleteCustomItem_missingOrOtherUser_throwsNotFound() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(closetItemRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deleteCustomItem(FIREBASE_UID, 9L))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Không tìm thấy")
                .satisfies(ex -> assertThat(((NotFoundException) ex).getCode())
                        .isEqualTo("CLOSET_ITEM_NOT_FOUND"));
        verify(closetItemRepository, never()).delete(any(ClosetItem.class));
    }

    @Test
    void findMatches_outerwearPairsWithPurchasedDress() {
        Product target = product(1L, 1L, "belted-wool-maxi-trench",
                "Belted Wool Maxi Trench Coat", "1023");
        Category outerwear = category(1L, "outerwear", "Áo khoác & Blazer");
        Product dress = product(2L, 2L, "sheer-polka-dot-ruffle-dress",
                "Sheer Polka-Dot Ruffle Dress", "1201");
        Category dresses = category(2L, "dresses", "Đầm & Váy liền");

        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(
                "belted-wool-maxi-trench", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(target));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(outerwear));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(
                1L, CatalogStatus.ACTIVE)).thenReturn(List.of(variant(1L, "Taupe")));
        when(closetPurchaseRepository.findCompletedPurchaseRows(USER_ID)).thenReturn(List.of(
                new ClosetPurchaseRow(2L, "Sheer Polka-Dot Ruffle Dress", "Blush", "M",
                        "https://cdn.example.com/dress.jpg", "ORD-9", PURCHASED_AT)
        ));
        when(productRepository.findByIdIn(List.of(2L))).thenReturn(List.of(dress));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(dresses));
        when(closetItemRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of());

        ClosetMatchResponse response = service.findMatches(FIREBASE_UID, "belted-wool-maxi-trench");

        assertThat(response.productSlug()).isEqualTo("belted-wool-maxi-trench");
        assertThat(response.productName()).isEqualTo("Belted Wool Maxi Trench Coat");
        assertThat(response.matches()).hasSize(1);
        assertThat(response.matches().get(0).source()).isEqualTo("PURCHASED");
        assertThat(response.matches().get(0).itemName()).isEqualTo("Sheer Polka-Dot Ruffle Dress");
        assertThat(response.matches().get(0).category()).isEqualTo("Đầm & Váy liền");
        assertThat(response.matches().get(0).color()).isEqualTo("Blush");
        assertThat(response.matches().get(0).reason())
                .contains("Chiếc Belted Wool Maxi Trench Coat này")
                .contains("Sheer Polka-Dot Ruffle Dress bạn đã mua");
    }

    @Test
    void findMatches_bagPairsWithCoatFromCustomCloset() {
        Product target = product(3L, 4L, "shoulder-bag-mocha", "Quilted Shoulder Bag", "1201");
        Category bags = category(4L, "bags", "Túi xách");

        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(
                "shoulder-bag-mocha", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(target));
        when(categoryRepository.findById(4L)).thenReturn(Optional.of(bags));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(
                3L, CatalogStatus.ACTIVE)).thenReturn(List.of(variant(3L, "Mocha")));
        when(closetPurchaseRepository.findCompletedPurchaseRows(USER_ID)).thenReturn(List.of());
        when(closetItemRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of(customItem(6L, "Houndstooth Cape Coat", "outerwear", "Noir")));

        ClosetMatchResponse response = service.findMatches(FIREBASE_UID, "shoulder-bag-mocha");

        assertThat(response.matches()).hasSize(1);
        assertThat(response.matches().get(0).source()).isEqualTo("CUSTOM");
        assertThat(response.matches().get(0).itemName()).isEqualTo("Houndstooth Cape Coat");
        assertThat(response.matches().get(0).category()).isEqualTo("outerwear");
        assertThat(response.matches().get(0).reason())
                .contains("Houndstooth Cape Coat trong tủ đồ của bạn");
    }

    @Test
    void findMatches_emptyCloset_returnsEmptyMatches() {
        Product target = product(1L, 2L, "sheer-polka-dot-ruffle-dress",
                "Sheer Polka-Dot Ruffle Dress", "1201");
        Category dresses = category(2L, "dresses", "Đầm & Váy liền");

        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(
                "sheer-polka-dot-ruffle-dress", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(target));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(dresses));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(
                1L, CatalogStatus.ACTIVE)).thenReturn(List.of(variant(1L, "Noir")));
        when(closetPurchaseRepository.findCompletedPurchaseRows(USER_ID)).thenReturn(List.of());
        when(closetItemRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of());

        ClosetMatchResponse response = service.findMatches(FIREBASE_UID,
                "sheer-polka-dot-ruffle-dress");

        assertThat(response.productSlug()).isEqualTo("sheer-polka-dot-ruffle-dress");
        assertThat(response.matches()).isEmpty();
    }

    @Test
    void findMatches_excludesSameCategoryItems() {
        Product target = product(1L, 2L, "sheer-polka-dot-ruffle-dress",
                "Sheer Polka-Dot Ruffle Dress", "1201");
        Category dresses = category(2L, "dresses", "Đầm & Váy liền");

        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(
                "sheer-polka-dot-ruffle-dress", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(target));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(dresses));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(
                1L, CatalogStatus.ACTIVE)).thenReturn(List.of(variant(1L, "Noir")));
        when(closetPurchaseRepository.findCompletedPurchaseRows(USER_ID)).thenReturn(List.of());
        when(closetItemRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of(customItem(8L, "Đầm lụa đen", "dresses", "Noir")));

        ClosetMatchResponse response = service.findMatches(FIREBASE_UID,
                "sheer-polka-dot-ruffle-dress");

        assertThat(response.matches()).isEmpty();
    }

    @Test
    void findMatches_unknownProduct_throwsNotFound() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(
                "missing-product", CatalogStatus.ACTIVE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findMatches(FIREBASE_UID, "missing-product"))
                .isInstanceOf(NotFoundException.class)
                .satisfies(ex -> assertThat(((NotFoundException) ex).getCode())
                        .isEqualTo("PRODUCT_NOT_FOUND"));
        verifyNoInteractions(closetItemRepository, closetPurchaseRepository);
    }
}
