package com.snidel.store.review.dto.response;

public record ReviewEligibilityResponse(
        boolean eligible,
        boolean alreadyReviewed,
        String purchasedSize,
        String reason
) {
}
