package com.snidel.store.fitcheck.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateFitCheckRoomRequest(
        @NotBlank(message = "Tiêu đề phòng không được để trống.")
        @Size(min = 3, max = 120, message = "Tiêu đề phòng phải từ 3 đến 120 ký tự.")
        String title,

        @NotBlank(message = "Tên người tạo không được để trống.")
        @Size(min = 1, max = 80, message = "Tên người tạo tối đa 80 ký tự.")
        String creatorName,

        @NotNull(message = "Danh sách sản phẩm không được để trống.")
        @Size(min = 2, max = 4, message = "Phòng fit-check cần từ 2 đến 4 sản phẩm.")
        List<String> productSlugs
) {
}
