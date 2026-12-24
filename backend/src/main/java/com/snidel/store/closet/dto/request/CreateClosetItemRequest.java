package com.snidel.store.closet.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateClosetItemRequest(
        @NotBlank(message = "Tên món đồ không được để trống.")
        @Size(max = 160, message = "Tên món đồ tối đa 160 ký tự.")
        String name,

        @NotBlank(message = "Danh mục không được để trống.")
        @Size(max = 60, message = "Danh mục tối đa 60 ký tự.")
        String category,

        @Size(max = 60, message = "Tên màu tối đa 60 ký tự.")
        String colorName,

        @Size(max = 300, message = "Ghi chú tối đa 300 ký tự.")
        String notes,

        @Size(max = 500, message = "URL ảnh tối đa 500 ký tự.")
        @Pattern(
                regexp = "^\\s*$|^https://.+$",
                message = "URL ảnh phải bắt đầu bằng https://."
        )
        String imageUrl
) {
}
