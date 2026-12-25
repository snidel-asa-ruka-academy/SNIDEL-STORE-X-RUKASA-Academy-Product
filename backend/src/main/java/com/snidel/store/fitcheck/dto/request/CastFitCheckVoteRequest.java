package com.snidel.store.fitcheck.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CastFitCheckVoteRequest(
        @NotBlank(message = "Sản phẩm bình chọn không được để trống.")
        String productSlug,

        @NotBlank(message = "Tên người bình chọn không được để trống.")
        @Size(min = 1, max = 60, message = "Tên người bình chọn tối đa 60 ký tự.")
        String voterName,

        @NotBlank(message = "Phản ứng không được để trống.")
        @Pattern(regexp = "LOVE|BEST_PICK|MAYBE|PASS", message = "Phản ứng chỉ hỗ trợ LOVE, BEST_PICK, MAYBE hoặc PASS.")
        String reaction,

        @Size(max = 300, message = "Bình luận tối đa 300 ký tự.")
        String comment
) {
}
