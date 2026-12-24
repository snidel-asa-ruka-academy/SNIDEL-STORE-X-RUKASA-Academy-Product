package com.snidel.store.lookbook.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

public record CreateLookbookRequest(
        @NotBlank(message = "Tiêu đề lookbook không được để trống.")
        @Size(min = 3, max = 120, message = "Tiêu đề lookbook phải từ 3 đến 120 ký tự.")
        String title,

        @Size(max = 500, message = "Mô tả tối đa 500 ký tự.")
        String description,

        @Pattern(regexp = "^(1023|1201)$", message = "Mã bộ sưu tập chỉ hỗ trợ 1023 hoặc 1201.")
        String editionCode,

        @NotNull(message = "Danh sách sản phẩm không được để trống.")
        @Size(min = 2, max = 6, message = "Lookbook cần từ 2 đến 6 sản phẩm.")
        List<Long> productIds,

        Map<Long, String> notes
) {
}
