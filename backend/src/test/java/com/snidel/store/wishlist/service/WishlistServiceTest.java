package com.snidel.store.wishlist.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.entity.ProductImage;
import com.snidel.store.catalog.repository.ProductImageRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.wishlist.dto.response.WishlistItemResponse;
import com.snidel.store.wishlist.entity.WishlistItem;
import com.snidel.store.wishlist.repository.WishlistItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WishlistServiceTest {

    private static final String FIREBASE_UID = "fire-uid-1";
    private static final long USER_ID = 7L;
    private static final long PRODUCT_ID = 11L;
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private WishlistItemRepository wishlistItemRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductImageRepository productImageRepository;
    @Mock
    private IdentityApi identityApi;

    @InjectMocks
    private WishlistService service;

    private static AuthenticatedUser user() {
        return new AuthenticatedUser(USER_ID, FIREBASE_UID, "an@example.com", "Nguyen An", "CUSTOMER", false);
    }

    private static Product product() {
        Product product = Product.builder()
                .categoryId(1L)
                .name("Áo tweed greige")
                .slug("ao-tweed-greige")
                .editionCode("SS26")
                .basePrice(new BigDecimal("1000000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(PRODUCT_ID);
        return product;
    }

    private static ProductImage primaryImage() {
        return ProductImage.builder()
                .productId(PRODUCT_ID)
                .imageUrl("https://cdn.example.com/tweed.jpg")
                .isPrimary(true)
                .displayOrder(0)
                .build();
    }

    private static WishlistItem item(long id) {
        WishlistItem item = WishlistItem.builder()
                .userId(USER_ID)
                .productId(PRODUCT_ID)
                .build();
        item.setId(id);
        item.setCreatedAt(CREATED_AT);
        return item;
    }

    @Test
    void listWishlist_returnsItemsWithProductAndPrimaryImage() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(wishlistItemRepository.findByUserIdOrderByCreatedAtDescIdDesc(USER_ID))
                .thenReturn(List.of(item(21L)));
        when(productRepository.findByIdIn(List.of(PRODUCT_ID))).thenReturn(List.of(product()));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of(primaryImage()));

        List<WishlistItemResponse> result = service.listWishlist(FIREBASE_UID);

        assertThat(result).hasSize(1);
        WishlistItemResponse response = result.get(0);
        assertThat(response.id()).isEqualTo(21L);
        assertThat(response.productId()).isEqualTo(PRODUCT_ID);
        assertThat(response.slug()).isEqualTo("ao-tweed-greige");
        assertThat(response.name()).isEqualTo("Áo tweed greige");
        assertThat(response.basePrice()).isEqualByComparingTo("1000000");
        assertThat(response.primaryImageUrl()).isEqualTo("https://cdn.example.com/tweed.jpg");
        assertThat(response.editionCode()).isEqualTo("SS26");
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
    }

    @Test
    void addToWishlist_whenAlreadyPresent_isIdempotent() {
        WishlistItem existing = item(21L);
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findByIdAndDeletedAtIsNull(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of(primaryImage()));
        when(wishlistItemRepository.findByUserIdAndProductId(USER_ID, PRODUCT_ID))
                .thenReturn(Optional.of(existing));

        WishlistItemResponse response = service.addToWishlist(FIREBASE_UID, PRODUCT_ID);

        assertThat(response.id()).isEqualTo(21L);
        assertThat(response.productId()).isEqualTo(PRODUCT_ID);
        verify(wishlistItemRepository, never()).save(any());
    }

    @Test
    void addToWishlist_whenNotPresent_savesNewItem() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findByIdAndDeletedAtIsNull(PRODUCT_ID)).thenReturn(Optional.of(product()));
        when(productImageRepository.findByProductIdInOrderByIsPrimaryDescDisplayOrderAscIdAsc(List.of(PRODUCT_ID)))
                .thenReturn(List.of(primaryImage()));
        when(wishlistItemRepository.findByUserIdAndProductId(USER_ID, PRODUCT_ID))
                .thenReturn(Optional.empty());
        when(wishlistItemRepository.save(any(WishlistItem.class))).thenAnswer(invocation -> {
            WishlistItem saved = invocation.getArgument(0);
            saved.setId(33L);
            saved.setCreatedAt(CREATED_AT);
            return saved;
        });

        WishlistItemResponse response = service.addToWishlist(FIREBASE_UID, PRODUCT_ID);

        assertThat(response.id()).isEqualTo(33L);
        assertThat(response.productId()).isEqualTo(PRODUCT_ID);
        assertThat(response.slug()).isEqualTo("ao-tweed-greige");
        assertThat(response.primaryImageUrl()).isEqualTo("https://cdn.example.com/tweed.jpg");
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);
        verify(wishlistItemRepository).save(any(WishlistItem.class));
    }

    @Test
    void addToWishlist_whenProductUnknown_throwsNotFound() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findByIdAndDeletedAtIsNull(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.addToWishlist(FIREBASE_UID, PRODUCT_ID))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("sản phẩm")
                .extracting(ex -> ((NotFoundException) ex).getCode())
                .isEqualTo("PRODUCT_NOT_FOUND");

        verifyNoInteractions(productImageRepository);
        verify(wishlistItemRepository, never()).save(any());
    }

    @Test
    void removeFromWishlist_whenPresent_deletesItem() {
        WishlistItem existing = item(21L);
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(wishlistItemRepository.findByUserIdAndProductId(USER_ID, PRODUCT_ID))
                .thenReturn(Optional.of(existing));

        service.removeFromWishlist(FIREBASE_UID, PRODUCT_ID);

        verify(wishlistItemRepository).delete(existing);
    }

    @Test
    void removeFromWishlist_whenAbsent_isIdempotent() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(wishlistItemRepository.findByUserIdAndProductId(USER_ID, PRODUCT_ID))
                .thenReturn(Optional.empty());

        service.removeFromWishlist(FIREBASE_UID, PRODUCT_ID);

        verify(wishlistItemRepository, never()).delete(any());
    }
}
