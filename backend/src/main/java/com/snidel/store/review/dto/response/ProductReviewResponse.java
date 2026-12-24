package com.snidel.store.review.dto.response;

import com.snidel.store.review.domain.FitFeedback;

import java.time.Instant;

public record ProductReviewResponse(
        Long id,
        String reviewerName,
        int rating,
        FitFeedback fitFeedback,
        String purchasedSize,
        Integer heightCm,
        Integer weightKg,
        String comment,
        boolean verifiedPurchase,
        Instant createdAt
) {
}
