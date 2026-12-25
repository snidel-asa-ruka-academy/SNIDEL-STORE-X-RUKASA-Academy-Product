package com.snidel.store.catalog.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.dto.response.DemandSignalsResponse;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.repository.RestockSubscriptionRepository;
import com.snidel.store.shared.exception.NotFoundException;
import com.snidel.store.wishlist.repository.WishlistItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DemandSignalsServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private RestockSubscriptionRepository restockSubscriptionRepository;
    @Mock
    private WishlistItemRepository wishlistItemRepository;

    @InjectMocks
    private DemandSignalsService service;

    private static Product product(long id, String slug) {
        Product product = Product.builder()
                .categoryId(1L)
                .name("Váy hoa nhí")
                .slug(slug)
                .basePrice(new BigDecimal("2490000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(id);
        return product;
    }

    @Test
    void getDemandSignals_countsWaitingRestockAndWishlistRows() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("vay-hoa-nhi", CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(product(5L, "vay-hoa-nhi")));
        when(restockSubscriptionRepository.countByProductIdAndStatus(5L, RestockStatus.WAITING)).thenReturn(4L);
        when(wishlistItemRepository.countByProductId(5L)).thenReturn(77L);

        DemandSignalsResponse response = service.getDemandSignals("vay-hoa-nhi");

        assertThat(response.productSlug()).isEqualTo("vay-hoa-nhi");
        assertThat(response.waitingRestockCount()).isEqualTo(4L);
        assertThat(response.wishlistCount()).isEqualTo(77L);
    }

    @Test
    void getDemandSignals_unknownOrHiddenProduct_throws404() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("hidden", CatalogStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getDemandSignals("hidden"))
                .isInstanceOf(NotFoundException.class)
                .extracting(ex -> ((NotFoundException) ex).getCode())
                .isEqualTo("PRODUCT_NOT_FOUND");
        verifyNoInteractions(restockSubscriptionRepository, wishlistItemRepository);
    }
}
