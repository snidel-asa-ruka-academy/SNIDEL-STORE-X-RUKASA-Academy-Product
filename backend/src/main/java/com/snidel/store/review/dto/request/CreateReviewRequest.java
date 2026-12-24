package com.snidel.store.review.dto.request;

import com.snidel.store.review.domain.FitFeedback;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateReviewRequest(
        @NotNull(message = "Số sao đánh giá không được để trống.")
        @Min(value = 1, message = "Số sao đánh giá phải từ 1 đến 5.")
        @Max(value = 5, message = "Số sao đánh giá phải từ 1 đến 5.")
        Integer rating,

        @NotNull(message = "Phản hồi form dáng không được để trống.")
        FitFeedback fitFeedback,

        @Min(value = 100, message = "Chiều cao phải từ 100 cm trở lên.")
        @Max(value = 250, message = "Chiều cao phải nhỏ hơn hoặc bằng 250 cm.")
        Integer heightCm,

        @Min(value = 20, message = "Cân nặng phải từ 20 kg trở lên.")
        @Max(value = 300, message = "Cân nặng phải nhỏ hơn hoặc bằng 300 kg.")
        Integer weightKg,

        @NotBlank(message = "Nội dung đánh giá không được để trống.")
        @Size(max = 1000, message = "Nội dung đánh giá tối đa 1000 ký tự.")
        String comment
) {
}
