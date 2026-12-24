package com.snidel.store.review.dto.response;

import com.snidel.store.review.domain.FitFeedback;
import com.snidel.store.review.domain.ReviewStatus;

import java.time.Instant;

public record AdminReviewResponse(
        Long id,
        Long productId,
        String productName,
        String productSlug,
        String reviewerName,
        int rating,
        FitFeedback fitFeedback,
        String purchasedSize,
        Integer heightCm,
        Integer weightKg,
        String comment,
        ReviewStatus status,
        boolean verifiedPurchase,
        Instant createdAt
) {
}
