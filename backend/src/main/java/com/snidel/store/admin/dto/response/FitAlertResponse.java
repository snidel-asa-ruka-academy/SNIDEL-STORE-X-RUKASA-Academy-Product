package com.snidel.store.admin.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record FitAlertResponse(
        Long productId,
        String productName,
        String productSlug,
        int totalReviews,
        int runsSmallCount,
        int trueToSizeCount,
        int runsLargeCount,
        String skewType,
        int skewPct,
        @JsonProperty("isStrongAlert") boolean isStrongAlert,
        String recommendation
) {
}
