package com.snidel.store.review.service;

import com.snidel.store.catalog.domain.CatalogStatus;
import com.snidel.store.catalog.entity.Category;
import com.snidel.store.catalog.entity.Product;
import com.snidel.store.catalog.repository.CategoryRepository;
import com.snidel.store.catalog.repository.ProductRepository;
import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.HemGuideCalculator;
import com.snidel.store.review.domain.ReviewStatus;
import com.snidel.store.review.dto.response.SizeTwinResponse;
import com.snidel.store.review.entity.ProductReview;
import com.snidel.store.review.repository.ProductReviewRepository;
import com.snidel.store.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SizeTwinService {

    public static final int TOLERANCE_HEIGHT_CM = 4;
    public static final int TOLERANCE_WEIGHT_KG = 5;
    public static final int MAX_TWINS = 5;
    public static final String CONFIDENCE_REVIEWS = "REVIEWS";
    public static final String CONFIDENCE_SIZE_CHART_FALLBACK = "SIZE_CHART_FALLBACK";

    private static final List<String> CANONICAL_SIZES = List.of("XS", "S", "M", "L");

    private final ProductReviewRepository reviewRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    @Transactional(readOnly = true)
    public SizeTwinResponse getSizeTwin(String slug, int heightCm, int weightKg) {
        Product product = loadActiveProduct(slug);
        String categorySlug = categoryRepository.findById(product.getCategoryId())
                .map(Category::getSlug)
                .orElse(null);

        List<ProductReview> reviews = reviewRepository
                .findByProductIdAndStatusOrderByCreatedAtDescIdDesc(product.getId(), ReviewStatus.PUBLISHED);

        int totalReviewsWithBody = (int) reviews.stream()
                .filter(review -> review.getComment() != null && !review.getComment().isBlank())
                .count();

        List<ProductReview> matched = reviews.stream()
                .filter(review -> review.getHeightCm() != null && review.getWeightKg() != null)
                .filter(review -> Math.abs(review.getHeightCm() - heightCm) <= TOLERANCE_HEIGHT_CM
                        && Math.abs(review.getWeightKg() - weightKg) <= TOLERANCE_WEIGHT_KG)
                .toList();

        SizeTwinResponse.FitBreakdown fitBreakdown = buildFitBreakdown(matched);
        Map<String, Long> sizeCounts = buildSizeCounts(matched);
        SizeTwinResponse.HemGuide hemGuide = HemGuideCalculator.calculate(
                product.getName(), categorySlug, heightCm);

        if (matched.isEmpty()) {
            return new SizeTwinResponse(
                    product.getSlug(),
                    heightCm,
                    weightKg,
                    TOLERANCE_HEIGHT_CM,
                    TOLERANCE_WEIGHT_KG,
                    0,
                    totalReviewsWithBody,
                    fallbackSizeForHeight(heightCm),
                    0,
                    CONFIDENCE_SIZE_CHART_FALLBACK,
                    fitBreakdown,
                    sizeCounts,
                    List.of(),
                    hemGuide
            );
        }

        SizeRecommendation recommendation = recommendSize(matched);
        int sharePct = recommendation == null
                ? 0
                : (int) Math.round(recommendation.count() * 100.0 / matched.size());
        List<SizeTwinResponse.Twin> twins = matched.stream()
                .limit(MAX_TWINS)
                .map(SizeTwinService::toTwin)
                .toList();

        return new SizeTwinResponse(
                product.getSlug(),
                heightCm,
                weightKg,
                TOLERANCE_HEIGHT_CM,
                TOLERANCE_WEIGHT_KG,
                matched.size(),
                totalReviewsWithBody,
                recommendation == null ? null : recommendation.size(),
                sharePct,
                CONFIDENCE_REVIEWS,
                fitBreakdown,
                sizeCounts,
                twins,
                hemGuide
        );
    }

    private Product loadActiveProduct(String slug) {
        if (slug == null || slug.isBlank()) {
            throw new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm.");
        }
        return productRepository
                .findBySlugAndStatusAndDeletedAtIsNull(slug.trim(), CatalogStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm."));
    }

    private static SizeTwinResponse.FitBreakdown buildFitBreakdown(List<ProductReview> matched) {
        long runsSmall = 0;
        long trueToSize = 0;
        long runsLarge = 0;
        for (ProductReview review : matched) {
            FitFeedback fit = review.getFitFeedback();
            if (fit == FitFeedback.RUNS_SMALL) {
                runsSmall++;
            } else if (fit == FitFeedback.TRUE_TO_SIZE) {
                trueToSize++;
            } else if (fit == FitFeedback.RUNS_LARGE) {
                runsLarge++;
            }
        }
        return new SizeTwinResponse.FitBreakdown(runsSmall, trueToSize, runsLarge);
    }

    private static Map<String, Long> buildSizeCounts(List<ProductReview> matched) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String size : CANONICAL_SIZES) {
            counts.put(size, 0L);
        }
        for (ProductReview review : matched) {
            String size = normalizeSize(review.getPurchasedSize());
            if (size != null && counts.containsKey(size)) {
                counts.put(size, counts.get(size) + 1L);
            }
        }
        return counts;
    }

    private static SizeRecommendation recommendSize(List<ProductReview> matched) {
        Map<String, long[]> stats = new LinkedHashMap<>();
        for (ProductReview review : matched) {
            String size = normalizeSize(review.getPurchasedSize());
            if (size == null) {
                continue;
            }
            long[] entry = stats.computeIfAbsent(size, ignored -> new long[2]);
            entry[0]++;
            if (review.getFitFeedback() == FitFeedback.TRUE_TO_SIZE) {
                entry[1]++;
            }
        }
        if (stats.isEmpty()) {
            return null;
        }
        return stats.entrySet().stream()
                .map(entry -> new SizeRecommendation(entry.getKey(), entry.getValue()[0], entry.getValue()[1]))
                .sorted(Comparator
                        .comparingLong(SizeRecommendation::count).reversed()
                        .thenComparing(Comparator.comparingLong(SizeRecommendation::trueToSizeCount).reversed())
                        .thenComparingInt(rec -> sizeOrder(rec.size()))
                        .thenComparing(SizeRecommendation::size))
                .findFirst()
                .orElse(null);
    }

    static String fallbackSizeForHeight(int heightCm) {
        if (heightCm <= 156) {
            return "XS";
        }
        if (heightCm <= 162) {
            return "S";
        }
        if (heightCm <= 168) {
            return "M";
        }
        return "L";
    }

    private static int sizeOrder(String size) {
        int index = CANONICAL_SIZES.indexOf(size);
        return index >= 0 ? index : CANONICAL_SIZES.size();
    }

    private static String normalizeSize(String size) {
        if (size == null) {
            return null;
        }
        String trimmed = size.trim().toUpperCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static SizeTwinResponse.Twin toTwin(ProductReview review) {
        return new SizeTwinResponse.Twin(
                review.getReviewerName(),
                review.getHeightCm() != null ? review.getHeightCm().intValue() : null,
                review.getWeightKg() != null ? review.getWeightKg().intValue() : null,
                review.getPurchasedSize(),
                review.getFitFeedback(),
                review.getRating() != null ? review.getRating().intValue() : 0,
                review.getComment()
        );
    }

    private record SizeRecommendation(String size, long count, long trueToSizeCount) {
    }
}
