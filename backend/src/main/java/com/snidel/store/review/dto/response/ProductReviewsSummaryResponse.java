package com.snidel.store.review.dto.response;

import com.snidel.store.review.domain.FitFeedback;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record ProductReviewsSummaryResponse(
        BigDecimal averageRating,
        long totalCount,
        Map<String, Long> ratingCounts,
        Map<FitFeedback, Long> fitCounts,
        List<ProductReviewResponse> reviews
) {
}
