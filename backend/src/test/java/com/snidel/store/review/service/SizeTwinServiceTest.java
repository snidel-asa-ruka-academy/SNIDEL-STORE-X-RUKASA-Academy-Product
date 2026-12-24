package com.snidel.store.review.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.CategoryRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.dto.response.SizeTwinResponse;
import com.snidel.store.review.entity.ProductReview;
import com.snidel.store.review.repository.ProductReviewRepository;
import com.snidel.store.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SizeTwinServiceTest {

    private static final String SLUG = "vay-lien-hoa-nhi";
    private static final long PRODUCT_ID = 12L;

    @Mock
    private ProductReviewRepository reviewRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private SizeTwinService service;

    private static Product activeProduct() {
        Product product = Product.builder()
                .categoryId(3L)
                .name("Váy liền hoa nhí")
                .slug(SLUG)
                .basePrice(new BigDecimal("2590000"))
                .status(CatalogStatus.ACTIVE)
                .build();
        product.setId(PRODUCT_ID);
        return product;
    }

    private static ProductReview review(long id, String reviewer, String size, FitFeedback fit,
                                        Integer heightCm, Integer weightKg, String comment, Instant createdAt) {
        ProductReview review = ProductReview.builder()
                .productId(PRODUCT_ID)
                .userId(id)
                .orderId(50L + id)
                .reviewerName(reviewer)
                .rating(5)
                .fitFeedback(fit)
                .purchasedSize(size)
                .heightCm(heightCm)
                .weightKg(weightKg)
                .comment(comment)
                .status(ReviewStatus.PUBLISHED)
                .build();
        review.setId(id);
        review.setCreatedAt(createdAt);
        return review;
    }

    @Test
    void matchingReviews_recommendsMostFrequentSizeAndBreaksTiesByTrueToSize() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(
                Category.builder().name("Đầm & Váy liền").slug("dresses").displayOrder(3).build()));
        Instant base = Instant.parse("2026-12-01T10:00:00Z");
        when(reviewRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(PRODUCT_ID, ReviewStatus.PUBLISHED))
                .thenReturn(List.of(
                        // matched S: 3 reviews, M: 3 reviews -> tie on count, S has more TRUE_TO_SIZE
                        review(1L, "Minh Anh", "S", FitFeedback.TRUE_TO_SIZE, 157, 47, "Đẹp", base.plusSeconds(10)),
                        review(2L, "Lan", "S", FitFeedback.TRUE_TO_SIZE, 158, 48, "Vừa", base.plusSeconds(9)),
                        review(3L, "Hà", "S", FitFeedback.RUNS_SMALL, 159, 49, "Hơi nhỏ", base.plusSeconds(8)),
                        review(4L, "Mai", "M", FitFeedback.TRUE_TO_SIZE, 160, 50, "Vừa", base.plusSeconds(7)),
                        review(5L, "Thu", "M", FitFeedback.RUNS_LARGE, 161, 51, "Rộng", base.plusSeconds(6)),
                        review(6L, "Linh", "M", FitFeedback.RUNS_LARGE, 156, 46, "Rộng", base.plusSeconds(5)),
                        // out of tolerance height -> excluded
                        review(7L, "Xa", "L", FitFeedback.TRUE_TO_SIZE, 180, 80, "Không khớp", base.plusSeconds(4))
                ));

        SizeTwinResponse response = service.getSizeTwin(SLUG, 158, 48);

        assertThat(response.productSlug()).isEqualTo(SLUG);
        assertThat(response.toleranceHeightCm()).isEqualTo(4);
        assertThat(response.toleranceWeightKg()).isEqualTo(5);
        assertThat(response.matchedCount()).isEqualTo(6);
        assertThat(response.totalReviewsWithBody()).isEqualTo(7);
        assertThat(response.recommendedSize()).isEqualTo("S");
        assertThat(response.recommendedSizeSharePct()).isEqualTo(50);
        assertThat(response.confidenceSource()).isEqualTo("REVIEWS");
        assertThat(response.fitBreakdown().runsSmallCount()).isEqualTo(1);
        assertThat(response.fitBreakdown().trueToSizeCount()).isEqualTo(3);
        assertThat(response.fitBreakdown().runsLargeCount()).isEqualTo(2);
        assertThat(response.sizeCounts()).containsEntry("XS", 0L)
                .containsEntry("S", 3L)
                .containsEntry("M", 3L)
                .containsEntry("L", 0L);
        assertThat(response.twins()).hasSize(5);
        assertThat(response.twins().get(0).reviewerName()).isEqualTo("Minh Anh");
        assertThat(response.twins().get(0).heightCm()).isEqualTo(157);
        assertThat(response.twins().get(0).weightKg()).isEqualTo(47);
        assertThat(response.twins().get(0).purchasedSize()).isEqualTo("S");
        assertThat(response.twins().get(0).fitFeedback()).isEqualTo(FitFeedback.TRUE_TO_SIZE);
        assertThat(response.twins().get(0).rating()).isEqualTo(5);
        assertThat(response.twins().get(0).comment()).isEqualTo("Đẹp");
        assertThat(response.hemGuide().garmentType()).isEqualTo("DRESS");
        assertThat(response.hemGuide().relativePositionPct()).isEqualTo(72);
    }

    @Test
    void noMatchingReviews_fallsBackToSizeChartSuggestion() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(categoryRepository.findById(3L)).thenReturn(Optional.empty());
        Instant base = Instant.parse("2026-12-01T10:00:00Z");
        when(reviewRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(PRODUCT_ID, ReviewStatus.PUBLISHED))
                .thenReturn(List.of(
                        review(1L, "Xa", "M", FitFeedback.TRUE_TO_SIZE, 185, 90, "Khác vóc dáng", base),
                        review(2L, "Xa 2", "L", FitFeedback.RUNS_SMALL, null, 55, "Thiếu chiều cao", base)
                ));

        SizeTwinResponse response = service.getSizeTwin(SLUG, 158, 48);

        assertThat(response.matchedCount()).isZero();
        assertThat(response.totalReviewsWithBody()).isEqualTo(2);
        assertThat(response.recommendedSize()).isEqualTo("S");
        assertThat(response.recommendedSizeSharePct()).isZero();
        assertThat(response.confidenceSource()).isEqualTo("SIZE_CHART_FALLBACK");
        assertThat(response.fitBreakdown().trueToSizeCount()).isZero();
        assertThat(response.sizeCounts().values()).allMatch(count -> count == 0L);
        assertThat(response.twins()).isEmpty();
    }

    @Test
    void fallbackSuggestionMapsHeightBands() {
        assertThat(SizeTwinService.fallbackSizeForHeight(135)).isEqualTo("XS");
        assertThat(SizeTwinService.fallbackSizeForHeight(156)).isEqualTo("XS");
        assertThat(SizeTwinService.fallbackSizeForHeight(157)).isEqualTo("S");
        assertThat(SizeTwinService.fallbackSizeForHeight(162)).isEqualTo("S");
        assertThat(SizeTwinService.fallbackSizeForHeight(163)).isEqualTo("M");
        assertThat(SizeTwinService.fallbackSizeForHeight(168)).isEqualTo("M");
        assertThat(SizeTwinService.fallbackSizeForHeight(169)).isEqualTo("L");
        assertThat(SizeTwinService.fallbackSizeForHeight(195)).isEqualTo("L");
    }

    @Test
    void unknownOrHiddenProduct_throws404() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull("missing", CatalogStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getSizeTwin("missing", 158, 48))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Không tìm thấy sản phẩm");
    }

    @Test
    void twinsAreCappedAtFiveNewestMatches() {
        when(productRepository.findBySlugAndStatusAndDeletedAtIsNull(SLUG, CatalogStatus.ACTIVE))
                .thenReturn(Optional.of(activeProduct()));
        when(categoryRepository.findById(3L)).thenReturn(Optional.empty());
        Instant base = Instant.parse("2026-12-01T10:00:00Z");
        List<ProductReview> reviews = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            reviews.add(review(i, "Khách " + i, "S", FitFeedback.TRUE_TO_SIZE, 158, 48, "Ok", base.minusSeconds(i)));
        }
        when(reviewRepository.findByProductIdAndStatusOrderByCreatedAtDescIdDesc(PRODUCT_ID, ReviewStatus.PUBLISHED))
                .thenReturn(reviews);

        SizeTwinResponse response = service.getSizeTwin(SLUG, 158, 48);

        assertThat(response.matchedCount()).isEqualTo(8);
        assertThat(response.twins()).hasSize(5);
        assertThat(response.recommendedSizeSharePct()).isEqualTo(100);
    }
}
