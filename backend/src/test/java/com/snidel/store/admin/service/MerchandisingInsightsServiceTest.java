package com.snidel.store.admin.service;

import com.snidel.store.admin.dto.response.FitAlertResponse;
import com.snidel.store.admin.dto.response.MerchandisingInsightsResponse;
import com.snidel.store.admin.dto.response.RestockPriorityResponse;
import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.catalog.repository.ProductVariantRepository;
import com.snidel.store.restock.entity.RestockStatus;
import com.snidel.store.restock.repository.RestockSubscriptionRepository;
import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.repository.ProductReviewRepository;
import com.snidel.store.wishlist.repository.WishlistItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MerchandisingInsightsServiceTest {

    @Mock
    private ProductReviewRepository reviewRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private RestockSubscriptionRepository restockSubscriptionRepository;
    @Mock
    private WishlistItemRepository wishlistItemRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;

    @InjectMocks
    private MerchandisingInsightsService service;

    private static Product product(long id, String name, String slug) {
        Product product = Product.builder()
                .categoryId(1L)
                .name(name)
                .slug(slug)
                .basePrice(new BigDecimal("1000000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(id);
        return product;
    }

    @Test
    void getInsights_aggregatesFitAlertsAndSortsBySkewThenTotal() {
        Product p1 = product(1L, "Áo tweed", "ao-tweed");
        Product p2 = product(2L, "Váy hoa", "vay-hoa");
        Product p3 = product(3L, "Cardigan", "cardigan");

        when(reviewRepository.countByProductIdAndFitFeedbackForStatus(ReviewStatus.PUBLISHED))
                .thenReturn(List.<Object[]>of(
                        new Object[]{1L, FitFeedback.RUNS_SMALL, 3L},
                        new Object[]{1L, FitFeedback.TRUE_TO_SIZE, 1L},
                        new Object[]{1L, FitFeedback.RUNS_LARGE, 1L},
                        new Object[]{2L, FitFeedback.RUNS_SMALL, 1L},
                        new Object[]{2L, FitFeedback.RUNS_LARGE, 2L},
                        new Object[]{3L, FitFeedback.TRUE_TO_SIZE, 1L}
                ));
        when(productRepository.findByIdIn(any())).thenReturn(List.of(p1, p2, p3));
        when(restockSubscriptionRepository.countByProductIdForStatus(RestockStatus.WAITING)).thenReturn(List.of());
        when(wishlistItemRepository.countByProductId()).thenReturn(List.of());

        MerchandisingInsightsResponse response = service.getInsights();

        List<FitAlertResponse> alerts = response.fitAlerts();
        assertThat(alerts).hasSize(3);
        // product 2: skewPct 67, total 3 -> first; product 1: skewPct 60, total 5 -> second
        assertThat(alerts.get(0).productId()).isEqualTo(2L);
        assertThat(alerts.get(0).productSlug()).isEqualTo("vay-hoa");
        assertThat(alerts.get(0).totalReviews()).isEqualTo(3);
        assertThat(alerts.get(0).runsSmallCount()).isEqualTo(1);
        assertThat(alerts.get(0).runsLargeCount()).isEqualTo(2);
        assertThat(alerts.get(0).skewType()).isEqualTo("RUNS_LARGE");
        assertThat(alerts.get(0).skewPct()).isEqualTo(67);
        assertThat(alerts.get(0).isStrongAlert()).isTrue();
        assertThat(alerts.get(0).recommendation()).contains("form rộng");

        assertThat(alerts.get(1).productId()).isEqualTo(1L);
        assertThat(alerts.get(1).totalReviews()).isEqualTo(5);
        assertThat(alerts.get(1).skewType()).isEqualTo("RUNS_SMALL");
        assertThat(alerts.get(1).skewPct()).isEqualTo(60);
        assertThat(alerts.get(1).isStrongAlert()).isTrue();
        assertThat(alerts.get(1).recommendation())
                .isEqualTo("Nên bổ sung ghi chú form nhỏ, khách nên tăng 1 size.");

        assertThat(alerts.get(2).productId()).isEqualTo(3L);
        assertThat(alerts.get(2).totalReviews()).isEqualTo(1);
        assertThat(alerts.get(2).skewPct()).isZero();
        assertThat(alerts.get(2).isStrongAlert()).isFalse();
        assertThat(alerts.get(2).recommendation()).contains("theo dõi");
        assertThat(response.restockPriority()).isEmpty();
    }

    @Test
    void getInsights_combinesRestockAndWishlistIntoDemandScore() {
        Product p1 = product(1L, "Áo tweed", "ao-tweed");
        Product p2 = product(2L, "Váy hoa", "vay-hoa");
        Product p3 = product(3L, "Cardigan", "cardigan");

        when(reviewRepository.countByProductIdAndFitFeedbackForStatus(ReviewStatus.PUBLISHED)).thenReturn(List.of());
        when(restockSubscriptionRepository.countByProductIdForStatus(RestockStatus.WAITING))
                .thenReturn(List.<Object[]>of(
                        new Object[]{2L, 4L},
                        new Object[]{1L, 1L}
                ));
        when(wishlistItemRepository.countByProductId())
                .thenReturn(List.<Object[]>of(
                        new Object[]{2L, 7L},
                        new Object[]{3L, 2L},
                        new Object[]{4L, 0L}
                ));
        when(productVariantRepository.sumStockByProductIds(anyCollection(), eq(CatalogStatus.ACTIVE)))
                .thenReturn(List.<Object[]>of(
                        new Object[]{2L, 2L},
                        new Object[]{1L, 10L}
                ));
        when(productRepository.findByIdIn(any())).thenReturn(List.of(p1, p2, p3));

        MerchandisingInsightsResponse response = service.getInsights();

        List<RestockPriorityResponse> priorities = response.restockPriority();
        assertThat(priorities).hasSize(3);
        assertThat(priorities.get(0).productId()).isEqualTo(2L);
        assertThat(priorities.get(0).waitingRestockCount()).isEqualTo(4);
        assertThat(priorities.get(0).wishlistCount()).isEqualTo(7);
        assertThat(priorities.get(0).totalStock()).isEqualTo(2);
        assertThat(priorities.get(0).demandScore()).isEqualTo(15);

        // p1 and p3 tie at demandScore 2, p1 wins on waitingRestockCount
        assertThat(priorities.get(1).productId()).isEqualTo(1L);
        assertThat(priorities.get(1).totalStock()).isEqualTo(10);
        assertThat(priorities.get(1).demandScore()).isEqualTo(2);
        assertThat(priorities.get(2).productId()).isEqualTo(3L);
        assertThat(priorities.get(2).waitingRestockCount()).isZero();
        assertThat(priorities.get(2).wishlistCount()).isEqualTo(2);
        assertThat(priorities.get(2).totalStock()).isZero();
        assertThat(priorities.get(2).demandScore()).isEqualTo(2);
    }

    @Test
    void getInsights_limitsRestockPriorityToTopTen() {
        List<Product> products = new ArrayList<>();
        List<Object[]> wishlistRows = new ArrayList<>();
        for (long id = 1; id <= 12; id++) {
            products.add(product(id, "Sản phẩm " + id, "sp-" + id));
            wishlistRows.add(new Object[]{id, id});
        }
        when(reviewRepository.countByProductIdAndFitFeedbackForStatus(ReviewStatus.PUBLISHED)).thenReturn(List.of());
        when(restockSubscriptionRepository.countByProductIdForStatus(RestockStatus.WAITING)).thenReturn(List.of());
        when(wishlistItemRepository.countByProductId()).thenReturn(wishlistRows);
        when(productVariantRepository.sumStockByProductIds(anyCollection(), eq(CatalogStatus.ACTIVE)))
                .thenReturn(List.of());
        when(productRepository.findByIdIn(any())).thenReturn(products);

        MerchandisingInsightsResponse response = service.getInsights();

        assertThat(response.restockPriority()).hasSize(10);
        assertThat(response.restockPriority().get(0).productId()).isEqualTo(12L);
        assertThat(response.restockPriority().get(9).productId()).isEqualTo(3L);
    }
}
