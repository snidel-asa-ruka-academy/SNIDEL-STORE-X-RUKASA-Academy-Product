package com.snidel.store.review.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.identity.api.AuthenticatedUser;
import com.snidel.store.identity.api.IdentityApi;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.dto.request.CreateReviewRequest;
import com.snidel.store.review.dto.response.AdminReviewResponse;
import com.snidel.store.review.dto.response.ProductReviewResponse;
import com.snidel.store.review.dto.response.ProductReviewsSummaryResponse;
import com.snidel.store.review.dto.response.ReviewEligibilityResponse;
import com.snidel.store.review.entity.ProductReview;
import com.snidel.store.review.repository.ProductReviewRepository;
import com.snidel.store.shared.exception.BadRequestException;
import com.snidel.store.shared.exception.ConflictException;
import com.snidel.store.shared.exception.ForbiddenException;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    private static final String SLUG = "ao-tweed-greige";
    private static final String FIREBASE_UID = "fire-uid-1";
    private static final long PRODUCT_ID = 11L;
    private static final long USER_ID = 7L;
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private ProductReviewRepository reviewRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private IdentityApi identityApi;

    @InjectMocks
    private ReviewService service;

    private static Product activeProduct() {
        Product product = Product.builder()
                .categoryId(1L)
                .name("Áo tweed greige")
                .slug(SLUG)
                .basePrice(new BigDecimal("1000000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(PRODUCT_ID);
        return product;
    }

    private static AuthenticatedUser user() {
        return new AuthenticatedUser(USER_ID, FIREBASE_UID, "an@example.com", "Nguyen An", "CUSTOMER", false);
    }

    private static OrderItem purchase(long orderId, String size) {
        return OrderItem.builder()
                .orderId(orderId)
                .productId(PRODUCT_ID)
                .variantId(101L)
                .productNameSnapshot("Áo tweed greige")
                .skuSnapshot("SKU-1")
                .colorSnapshot("Greige")
                .sizeSnapshot(size)
                .unitPrice(new BigDecimal("1000000"))
                .quantity(1)
                .lineTotal(new BigDecimal("1000000"))
                .build();
    }

    private static ProductReview review(
            long id, int rating, FitFeedback fit, ReviewStatus status, Long orderId, Instant createdAt) {
        ProductReview review = ProductReview.builder()
                .productId(PRODUCT_ID)
                .userId(USER_ID)
                .orderId(orderId)
                .reviewerName("Khách A")
                .rating(rating)
                .fitFeedback(fit)
                .purchasedSize("M")
                .heightCm(162)
                .weightKg(50)
                .comment("Chất vải đẹp")
                .status(status)
                .build();
        review.setId(id);
        review.setCreatedAt(createdAt);
        return review;
    }

    @Test
    void getPublicReviews_computesAverageRatingCountsAndFitCounts() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(PRODUCT_ID, ReviewStatus.PUBLISHED))
                .thenReturn(List.of(
                        review(1L, 5, FitFeedback.TRUE_TO_SIZE, ReviewStatus.PUBLISHED, 55L, CREATED_AT),
                        review(2L, 4, FitFeedback.TRUE_TO_SIZE, ReviewStatus.PUBLISHED, 56L, CREATED_AT),
                        review(3L, 4, FitFeedback.RUNS_SMALL, ReviewStatus.PUBLISHED, 57L, CREATED_AT),
                        review(4L, 3, FitFeedback.RUNS_LARGE, ReviewStatus.PUBLISHED, 58L, CREATED_AT),
                        review(5L, 5, FitFeedback.TRUE_TO_SIZE, ReviewStatus.PUBLISHED, 59L, CREATED_AT)
                ));

        ProductReviewsSummaryResponse summary = service.getPublicReviews(SLUG);

        assertThat(summary.averageRating()).isEqualByComparingTo("4.2");
        assertThat(summary.totalCount()).isEqualTo(5);
        assertThat(summary.ratingCounts())
                .containsEntry("1", 0L)
                .containsEntry("2", 0L)
                .containsEntry("3", 1L)
                .containsEntry("4", 2L)
                .containsEntry("5", 2L);
        assertThat(summary.fitCounts())
                .containsEntry(FitFeedback.RUNS_SMALL, 1L)
                .containsEntry(FitFeedback.TRUE_TO_SIZE, 3L)
                .containsEntry(FitFeedback.RUNS_LARGE, 1L);
        assertThat(summary.reviews()).hasSize(5);
        assertThat(summary.reviews().get(0).verifiedPurchase()).isTrue();
        assertThat(summary.reviews().get(0).heightCm()).isEqualTo(162);
        assertThat(summary.reviews().get(0).weightKg()).isEqualTo(50);
    }

    @Test
    void getPublicReviews_noReviews_returnsZeroedSummary() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(PRODUCT_ID, ReviewStatus.PUBLISHED))
                .thenReturn(List.of());

        ProductReviewsSummaryResponse summary = service.getPublicReviews(SLUG);

        assertThat(summary.averageRating()).isEqualByComparingTo("0.0");
        assertThat(summary.totalCount()).isZero();
        assertThat(summary.ratingCounts().values()).allMatch(count -> count == 0L);
        assertThat(summary.fitCounts().values()).allMatch(count -> count == 0L);
        assertThat(summary.reviews()).isEmpty();
    }

    @Test
    void getPublicReviews_unknownProduct_throws404() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("missing", CatalogStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getPublicReviews("missing"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getEligibility_unpurchased_returnsNotEligible() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.existsByProductIdAndUserId(PRODUCT_ID, USER_ID)).thenReturn(false);
        when(orderItemRepository.findVerifiedPurchaseItems(USER_ID, PRODUCT_ID)).thenReturn(List.of());

        ReviewEligibilityResponse response = service.getEligibility(SLUG, FIREBASE_UID);

        assertThat(response.eligible()).isFalse();
        assertThat(response.alreadyReviewed()).isFalse();
        assertThat(response.purchasedSize()).isNull();
        assertThat(response.reason()).isNotBlank();
    }

    @Test
    void getEligibility_purchased_returnsEligibleWithPurchasedSize() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.existsByProductIdAndUserId(PRODUCT_ID, USER_ID)).thenReturn(false);
        when(orderItemRepository.findVerifiedPurchaseItems(USER_ID, PRODUCT_ID))
                .thenReturn(List.of(purchase(55L, "M")));

        ReviewEligibilityResponse response = service.getEligibility(SLUG, FIREBASE_UID);

        assertThat(response.eligible()).isTrue();
        assertThat(response.alreadyReviewed()).isFalse();
        assertThat(response.purchasedSize()).isEqualTo("M");
        assertThat(response.reason()).isNull();
    }

    @Test
    void getEligibility_duplicate_returnsAlreadyReviewed() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.existsByProductIdAndUserId(PRODUCT_ID, USER_ID)).thenReturn(true);
        when(orderItemRepository.findVerifiedPurchaseItems(USER_ID, PRODUCT_ID))
                .thenReturn(List.of(purchase(55L, "M")));

        ReviewEligibilityResponse response = service.getEligibility(SLUG, FIREBASE_UID);

        assertThat(response.eligible()).isFalse();
        assertThat(response.alreadyReviewed()).isTrue();
        assertThat(response.purchasedSize()).isEqualTo("M");
        assertThat(response.reason()).isNotBlank();
    }

    @Test
    void createReview_success_publishesVerifiedReview() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.existsByProductIdAndUserId(PRODUCT_ID, USER_ID)).thenReturn(false);
        when(orderItemRepository.findVerifiedPurchaseItems(USER_ID, PRODUCT_ID))
                .thenReturn(List.of(purchase(55L, "M")));
        when(reviewRepository.save(any())).thenAnswer(invocation -> {
            ProductReview saved = invocation.getArgument(0);
            saved.setId(100L);
            saved.setCreatedAt(CREATED_AT);
            return saved;
        });

        ProductReviewResponse response = service.createReview(
                SLUG,
                FIREBASE_UID,
                new CreateReviewRequest(5, FitFeedback.TRUE_TO_SIZE, 162, 50, "  Rất đẹp  ")
        );

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.reviewerName()).isEqualTo("Nguyen An");
        assertThat(response.rating()).isEqualTo(5);
        assertThat(response.fitFeedback()).isEqualTo(FitFeedback.TRUE_TO_SIZE);
        assertThat(response.purchasedSize()).isEqualTo("M");
        assertThat(response.heightCm()).isEqualTo(162);
        assertThat(response.weightKg()).isEqualTo(50);
        assertThat(response.comment()).isEqualTo("Rất đẹp");
        assertThat(response.verifiedPurchase()).isTrue();
        assertThat(response.createdAt()).isEqualTo(CREATED_AT);

        verify(reviewRepository).save(any(ProductReview.class));
    }

    @Test
    void createReview_notPurchased_throws403() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.existsByProductIdAndUserId(PRODUCT_ID, USER_ID)).thenReturn(false);
        when(orderItemRepository.findVerifiedPurchaseItems(USER_ID, PRODUCT_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> service.createReview(
                SLUG,
                FIREBASE_UID,
                new CreateReviewRequest(5, FitFeedback.TRUE_TO_SIZE, 162, 50, "Rất đẹp")
        )).isInstanceOf(ForbiddenException.class);

        verify(reviewRepository, never()).save(any());
    }

    @Test
    void createReview_duplicate_throws409() {
        when(identityApi.requireActiveUser(FIREBASE_UID)).thenReturn(user());
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.existsByProductIdAndUserId(PRODUCT_ID, USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.createReview(
                SLUG,
                FIREBASE_UID,
                new CreateReviewRequest(5, FitFeedback.TRUE_TO_SIZE, 162, 50, "Rất đẹp")
        )).isInstanceOf(ConflictException.class);

        verify(reviewRepository, never()).save(any());
    }

    @Test
    void createReview_invalidPayload_throws400BeforeLoadingUser() {
        assertThatThrownBy(() -> service.createReview(
                SLUG,
                FIREBASE_UID,
                new CreateReviewRequest(0, FitFeedback.TRUE_TO_SIZE, 162, 50, "Rất đẹp")
        )).isInstanceOf(BadRequestException.class);

        verify(identityApi, never()).requireActiveUser(any());
    }

    @Test
    void listAdminReviews_filtersByStatusAndIncludesProductInfo() {
        when(reviewRepository.findByStatusOrderByCreatedAtDescIdDesc(ReviewStatus.HIDDEN))
                .thenReturn(List.of(review(1L, 4, FitFeedback.RUNS_SMALL, ReviewStatus.HIDDEN, 55L, CREATED_AT)));
        when(productRepository.findByIdIn(List.of(PRODUCT_ID))).thenReturn(List.of(activeProduct()));

        List<AdminReviewResponse> result = service.listAdminReviews(ReviewStatus.HIDDEN);

        assertThat(result).hasSize(1);
        AdminReviewResponse item = result.get(0);
        assertThat(item.productId()).isEqualTo(PRODUCT_ID);
        assertThat(item.productName()).isEqualTo("Áo tweed greige");
        assertThat(item.productSlug()).isEqualTo(SLUG);
        assertThat(item.status()).isEqualTo(ReviewStatus.HIDDEN);
        assertThat(item.rating()).isEqualTo(4);
        assertThat(item.fitFeedback()).isEqualTo(FitFeedback.RUNS_SMALL);
        assertThat(item.reviewerName()).isEqualTo("Khách A");
        assertThat(item.comment()).isEqualTo("Chất vải đẹp");
    }

    @Test
    void updateReviewStatus_hidesAndUnhides() {
        ProductReview existing = review(1L, 5, FitFeedback.TRUE_TO_SIZE, ReviewStatus.PUBLISHED, 55L, CREATED_AT);
        when(reviewRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(reviewRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(activeProduct()));

        AdminReviewResponse hidden = service.updateReviewStatus(1L, ReviewStatus.HIDDEN);
        assertThat(hidden.status()).isEqualTo(ReviewStatus.HIDDEN);
        assertThat(existing.getStatus()).isEqualTo(ReviewStatus.HIDDEN);

        AdminReviewResponse published = service.updateReviewStatus(1L, ReviewStatus.PUBLISHED);
        assertThat(published.status()).isEqualTo(ReviewStatus.PUBLISHED);
        assertThat(existing.getStatus()).isEqualTo(ReviewStatus.PUBLISHED);
    }

    @Test
    void updateReviewStatus_unknownReview_throws404() {
        when(reviewRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateReviewStatus(404L, ReviewStatus.HIDDEN))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void buildSummaryTexts_returnsCompactFitSummaryForProductsWithPublishedReviews() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(PRODUCT_ID, ReviewStatus.PUBLISHED))
                .thenReturn(List.of(
                        review(1L, 5, FitFeedback.TRUE_TO_SIZE, ReviewStatus.PUBLISHED, 55L, CREATED_AT),
                        review(2L, 4, FitFeedback.RUNS_SMALL, ReviewStatus.PUBLISHED, 56L, CREATED_AT)
                ));

        Map<String, String> summaries = service.buildSummaryTexts(List.of(SLUG));

        assertThat(summaries).containsKey(SLUG);
        String text = summaries.get(SLUG);
        assertThat(text).contains("Đánh giá thật");
        assertThat(text).contains("2 lượt");
        assertThat(text).contains("4.5/5 sao");
        assertThat(text).contains("1/2 chuẩn size");
        assertThat(text).contains("1/2 chạy nhỏ");
    }

    @Test
    void buildSummaryTexts_skipsProductsWithoutPublishedReviews() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(reviewRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(PRODUCT_ID, ReviewStatus.PUBLISHED))
                .thenReturn(List.of());

        assertThat(service.buildSummaryTexts(List.of(SLUG))).isEmpty();
    }
}
