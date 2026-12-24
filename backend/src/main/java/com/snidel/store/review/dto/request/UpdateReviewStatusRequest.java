package com.snidel.store.review.dto.request;

import com.snidel.store.review.domain.ReviewStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateReviewStatusRequest(
        @NotNull(message = "Trạng thái đánh giá không được để trống.")
        ReviewStatus status
) {
}
