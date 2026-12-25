package com.snidel.store.gift.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.entity.ProductVariant;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.gift.dto.request.ClaimGiftRequest;
import com.snidel.store.gift.dto.request.CreateGiftRequest;
import com.snidel.store.gift.dto.response.AdminGiftSummaryResponse;
import com.snidel.store.gift.dto.response.GiftCardResponse;
import com.snidel.store.gift.dto.response.GiftCreatedResponse;
import com.snidel.store.gift.dto.response.GiftVariantResponse;
import com.snidel.store.gift.entity.GiftOrder;
import com.snidel.store.gift.repository.GiftOrderRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GiftServiceTest {

    private static final String FIREBASE_UID = "fire-uid-1";
    private static final long USER_ID = 7L;
    private static final long PRODUCT_ID = 1L;
    private static final String TOKEN = "gift_0123456789abcdef";
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant CLAIMED_AT = Instant.parse("2026-12-02T09:30:00Z");

    @Mock
    private GiftOrderRepository giftOrderRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Mock
    private IdentityApi identityApi;
    @Mock
    private Clock clock;

    @InjectMocks
    private GiftService service;

    private static AuthenticatedUser user() {
        return new AuthenticatedUser(USER_ID, FIREBASE_UID, "an@example.com", "Nguyen An", "CUSTOMER", false);
    }

    private static Product product() {
        Product product = Product.builder()
                .categoryId(1L)
                .name("Áo tweed")
                .slug("ao-tweed")
                .editionCode("1023")
                .basePrice(new BigDecimal("1500000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(PRODUCT_ID);
        return product;
    }

    private static ProductVariant variant(long id, long productId, int stock, CatalogStatus status) {
        ProductVariant variant = ProductVariant.builder()
                .productId(productId)
                .sku("SKU-" + id)
                .colorName("Kem")
                .colorHex("#F5F0E6")
                .size("M")
                .price(new BigDecimal("1500000"))
                .compareAtPrice(new BigDecimal("1800000"))
                .stock(stock)
                .status(status)
                .build();
        variant.setId(id);
        return variant;
    }

    private static GiftOrder giftOrder(String status) {
        GiftOrder order = GiftOrder.builder()
                .giftToken(TOKEN)
                .senderUserId(USER_ID)
                .senderName("Nguyen An")
                .recipientName("Tran Binh")
                .giftMessage("Chúc mừng sinh nhật")
                .productId(PRODUCT_ID)
                .editionCode("1023")
                .status(status)
                .build();
        order.setId(100L);
        order.setCreatedAt(CREATED_AT);
        return order;
    }

    private void stubCardLookups() {
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(PRODUCT_ID, CatalogStatus.ACTIVE))
                .thenReturn(List.of(variant(11L, PRODUCT_ID, 5, CatalogStatus.ACTIVE)));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of(ProductImage.builder()
                        .productId(PRODUCT_ID)
                        .imageUrl("https://cdn/1.jpg")
                        .isPrimary(true)
                        .build()));
    }

    private static void assertNoPriceField(Class<?> recordType) {
        for (RecordComponent component : recordType.getRecordComponents()) {
            assertThat(component.getName().toLowerCase(Locale.ROOT))
                    .as("component %s of %s must not expose a price", component.getName(), recordType.getSimpleName())
                    .doesNotContain("price");
        }
    }

    @Test
    void createGift_persistsPendingClaimGiftWithOpaqueToken() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("ao-tweed", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(product()));
        when(giftOrderRepository.existsByGiftToken(anyString())).thenReturn(false);
        when(giftOrderRepository.save(any(GiftOrder.class))).thenAnswer(inv -> {
            GiftOrder saved = inv.getArgument(0);
            saved.setId(100L);
            saved.setCreatedAt(CREATED_AT);
            return saved;
        });

        CreateGiftRequest req = new CreateGiftRequest(
                "  Nguyen An ", "  Tran Binh ", "  Chúc mừng sinh nhật  ", "ao-tweed", null);

        GiftCreatedResponse response = service.createGift(FIREBASE_UID, req);

        assertThat(response.giftToken()).matches("gift_[0-9a-f]{16}");
        assertThat(response.status()).isEqualTo(GiftService.STATUS_PENDING_CLAIM);
        assertThat(response.productName()).isEqualTo("Áo tweed");
        assertThat(response.recipientName()).isEqualTo("Tran Binh");
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);

        ArgumentCaptor<GiftOrder> captor = ArgumentCaptor.forClass(GiftOrder.class);
        verify(giftOrderRepository).save(captor.capture());
        GiftOrder saved = captor.getValue();
        assertThat(saved.getSenderUserId()).isEqualTo(USER_ID);
        assertThat(saved.getSenderName()).isEqualTo("Nguyen An");
        assertThat(saved.getGiftMessage()).isEqualTo("Chúc mừng sinh nhật");
        assertThat(saved.getProductId()).isEqualTo(PRODUCT_ID);
        assertThat(saved.getEditionCode()).isEqualTo("1023");
        assertThat(saved.getStatus()).isEqualTo(GiftService.STATUS_PENDING_CLAIM);
        assertThat(saved.getClaimedAt()).isNull();
    }

    @Test
    void createGift_missingOrInactiveProduct_throws404() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("missing", CatalogStatus.ACTIVE))
                .thenReturn(Optional.empty());
        CreateGiftRequest req = new CreateGiftRequest("Nguyen An", "Tran Binh", null, "missing", null);

        assertThatThrownBy(() -> service.createGift(FIREBASE_UID, req))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("PRODUCT_NOT_FOUND");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void getGiftCard_returnsInStockVariantsOnlyAndNoPriceFields() {
        when(giftOrderRepository.findByGiftToken(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_PENDING_CLAIM)));
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productVariantRepository.findByProductIdAndStatusOrderByIdAsc(PRODUCT_ID, CatalogStatus.ACTIVE))
                .thenReturn(List.of(
                        variant(11L, PRODUCT_ID, 5, CatalogStatus.ACTIVE),
                        variant(12L, PRODUCT_ID, 0, CatalogStatus.ACTIVE)
                ));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of(ProductImage.builder()
                        .productId(PRODUCT_ID)
                        .imageUrl("https://cdn/1.jpg")
                        .isPrimary(true)
                        .build()));

        GiftCardResponse response = service.getGiftCard(TOKEN);

        assertThat(response.giftToken()).isEqualTo(TOKEN);
        assertThat(response.senderName()).isEqualTo("Nguyen An");
        assertThat(response.recipientName()).isEqualTo("Tran Binh");
        assertThat(response.giftMessage()).isEqualTo("Chúc mừng sinh nhật");
        assertThat(response.productName()).isEqualTo("Áo tweed");
        assertThat(response.productSlug()).isEqualTo("ao-tweed");
        assertThat(response.primaryImageUrl()).isEqualTo("https://cdn/1.jpg");
        assertThat(response.editionCode()).isEqualTo("1023");
        assertThat(response.status()).isEqualTo(GiftService.STATUS_PENDING_CLAIM);
        assertThat(response.availableVariants()).hasSize(1);
        GiftVariantResponse variant = response.availableVariants().get(0);
        assertThat(variant.id()).isEqualTo(11L);
        assertThat(variant.colorName()).isEqualTo("Kem");
        assertThat(variant.colorHex()).isEqualTo("#F5F0E6");
        assertThat(variant.size()).isEqualTo("M");
        assertThat(variant.stock()).isEqualTo(5);
        assertThat(response.claimedAt()).isNull();
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);

        assertNoPriceField(GiftCardResponse.class);
        assertNoPriceField(GiftVariantResponse.class);
    }

    @Test
    void getGiftCard_missingToken_throws404() {
        when(giftOrderRepository.findByGiftToken("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getGiftCard("missing"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("GIFT_NOT_FOUND");
        verifyNoInteractions(productRepository, productVariantRepository, productImageRepository);
    }

    @Test
    void claimGift_setsSelectedVariantContactAndStatus() {
        GiftOrder order = giftOrder(GiftService.STATUS_PENDING_CLAIM);
        when(giftOrderRepository.findByGiftToken(TOKEN)).thenReturn(Optional.of(order));
        when(productVariantRepository.findById(11L))
                .thenReturn(Optional.of(variant(11L, PRODUCT_ID, 3, CatalogStatus.ACTIVE)));
        when(giftOrderRepository.save(any(GiftOrder.class))).thenAnswer(inv -> inv.getArgument(0));
        when(clock.instant()).thenReturn(CLAIMED_AT);
        stubCardLookups();

        ClaimGiftRequest req = new ClaimGiftRequest(11L, " 0901234567 ", " 12 Le Loi, Q1 ");

        GiftCardResponse response = service.claimGift(TOKEN, req);

        assertThat(order.getSelectedVariantId()).isEqualTo(11L);
        assertThat(order.getRecipientPhone()).isEqualTo("0901234567");
        assertThat(order.getShippingAddress()).isEqualTo("12 Le Loi, Q1");
        assertThat(order.getStatus()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(order.getClaimedAt()).isEqualTo(CLAIMED_AT);
        assertThat(response.status()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(response.claimedAt()).isEqualTo(CLAIMED_AT);
        verify(giftOrderRepository).save(order);
    }

    @Test
    void claimGift_alreadyClaimed_throws409() {
        when(giftOrderRepository.findByGiftToken(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_CLAIMED)));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("GIFT_ALREADY_CLAIMED");
        verify(giftOrderRepository, never()).save(any());
        verifyNoInteractions(productVariantRepository);
    }

    @Test
    void claimGift_variantOutOfStock_throws409() {
        when(giftOrderRepository.findByGiftToken(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_PENDING_CLAIM)));
        when(productVariantRepository.findById(11L))
                .thenReturn(Optional.of(variant(11L, PRODUCT_ID, 0, CatalogStatus.ACTIVE)));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void claimGift_variantFromAnotherProduct_throws409() {
        when(giftOrderRepository.findByGiftToken(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_PENDING_CLAIM)));
        when(productVariantRepository.findById(11L))
                .thenReturn(Optional.of(variant(11L, 99L, 3, CatalogStatus.ACTIVE)));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");
        verify(giftOrderRepository, never()).save(any());
    }

    @Test
    void claimGift_inactiveVariantOrMissing_throws409() {
        when(giftOrderRepository.findByGiftToken(TOKEN))
                .thenReturn(Optional.of(giftOrder(GiftService.STATUS_PENDING_CLAIM)));
        when(productVariantRepository.findById(11L))
                .thenReturn(Optional.of(variant(11L, PRODUCT_ID, 3, CatalogStatus.HIDDEN)));

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");

        when(productVariantRepository.findById(12L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.claimGift(TOKEN, new ClaimGiftRequest(12L, "0901234567", "12 Le Loi")))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("VARIANT_OUT_OF_STOCK");
    }

    @Test
    void claimGift_missingToken_throws404() {
        when(giftOrderRepository.findByGiftToken("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.claimGift("missing", new ClaimGiftRequest(11L, "0901234567", "12 Le Loi")))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("GIFT_NOT_FOUND");
    }

    @Test
    void getMyGifts_listsGiftsSentByCallerNewestFirst() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        GiftOrder newest = giftOrder(GiftService.STATUS_CLAIMED);
        newest.setGiftToken("gift_newest");
        GiftOrder older = giftOrder(GiftService.STATUS_PENDING_CLAIM);
        older.setGiftToken("gift_older");
        when(giftOrderRepository.findBySenderUserIdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of(newest, older));
        when(productRepository.findByIdIn(List.of(PRODUCT_ID))).thenReturn(List.of(product()));

        List<GiftCreatedResponse> result = service.getMyGifts(FIREBASE_UID);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).giftToken()).isEqualTo("gift_newest");
        assertThat(result.get(0).status()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(result.get(1).giftToken()).isEqualTo("gift_older");
        assertThat(result.get(0).productName()).isEqualTo("Áo tweed");
        verify(giftOrderRepository).findBySenderUserIdOrderByCreatedAtDescIdDesc(USER_ID);
    }

    @Test
    void getMyGifts_empty_returnsEmptyWithoutProductLookup() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(giftOrderRepository.findBySenderUserIdOrderByCreatedAtDescIdDesc(USER_ID)).thenReturn(List.of());

        List<GiftCreatedResponse> result = service.getMyGifts(FIREBASE_UID);

        assertThat(result).isEmpty();
        verifyNoInteractions(productRepository);
    }

    @Test
    void listAdminGifts_enrichesProductAndVariantInBatch() {
        GiftOrder claimed = giftOrder(GiftService.STATUS_CLAIMED);
        claimed.setSelectedVariantId(11L);
        claimed.setClaimedAt(CLAIMED_AT);
        GiftOrder pending = giftOrder(GiftService.STATUS_PENDING_CLAIM);
        pending.setGiftToken("gift_pending");
        pending.setId(101L);
        when(giftOrderRepository.findTop100ByOrderByCreatedAtDescIdDesc())
                .thenReturn(List.of(claimed, pending));
        when(productRepository.findByIdIn(List.of(PRODUCT_ID))).thenReturn(List.of(product()));
        when(productVariantRepository.findByIdIn(List.of(11L)))
                .thenReturn(List.of(variant(11L, PRODUCT_ID, 5, CatalogStatus.ACTIVE)));

        List<AdminGiftSummaryResponse> result = service.listAdminGifts(null);

        assertThat(result).hasSize(2);
        AdminGiftSummaryResponse first = result.get(0);
        assertThat(first.id()).isEqualTo(100L);
        assertThat(first.giftToken()).isEqualTo(TOKEN);
        assertThat(first.status()).isEqualTo(GiftService.STATUS_CLAIMED);
        assertThat(first.senderName()).isEqualTo("Nguyen An");
        assertThat(first.productSlug()).isEqualTo("ao-tweed");
        assertThat(first.productTitle()).isEqualTo("Áo tweed");
        assertThat(first.recipientName()).isEqualTo("Tran Binh");
        assertThat(first.selectedColor()).isEqualTo("Kem");
        assertThat(first.selectedSize()).isEqualTo("M");
        assertThat(first.createdAt()).isEqualTo(CREATED_AT);
        assertThat(first.claimedAt()).isEqualTo(CLAIMED_AT);

        AdminGiftSummaryResponse second = result.get(1);
        assertThat(second.selectedColor()).isNull();
        assertThat(second.selectedSize()).isNull();
        assertThat(second.claimedAt()).isNull();

        verify(productRepository).findByIdIn(List.of(PRODUCT_ID));
        verify(productVariantRepository).findByIdIn(List.of(11L));
    }

    @Test
    void listAdminGifts_withStatusFilter_usesFilteredQuery() {
        when(giftOrderRepository.findTop100ByStatusOrderByCreatedAtDescIdDesc(GiftService.STATUS_PENDING_CLAIM))
                .thenReturn(List.of());

        List<AdminGiftSummaryResponse> result = service.listAdminGifts(" PENDING_CLAIM ");

        assertThat(result).isEmpty();
        verifyNoInteractions(productRepository, productVariantRepository);
    }
}
