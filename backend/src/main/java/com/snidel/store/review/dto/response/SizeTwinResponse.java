package com.snidel.store.review.dto.response;

import com.snidel.store.review.domain.FitFeedback;

import java.util.List;
import java.util.Map;

public record SizeTwinResponse(
        String productSlug,
        int heightCm,
        int weightKg,
        int toleranceHeightCm,
        int toleranceWeightKg,
        int matchedCount,
        int totalReviewsWithBody,
        String recommendedSize,
        int recommendedSizeSharePct,
        String confidenceSource,
        FitBreakdown fitBreakdown,
        Map<String, Long> sizeCounts,
        List<Twin> twins,
        HemGuide hemGuide
) {
    public SizeTwinResponse {
        twins = twins == null ? List.of() : List.copyOf(twins);
    }

    public record FitBreakdown(
            long runsSmallCount,
            long trueToSizeCount,
            long runsLargeCount
    ) {
    }

    public record Twin(
            String reviewerName,
            Integer heightCm,
            Integer weightKg,
            String purchasedSize,
            FitFeedback fitFeedback,
            int rating,
            String comment
    ) {
    }

    public record HemGuide(
            String garmentType,
            String label,
            int relativePositionPct
    ) {
    }
}
