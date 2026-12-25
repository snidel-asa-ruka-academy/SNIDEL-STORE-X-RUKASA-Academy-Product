package com.snidel.store.catalog.dto.request;

import jakarta.validation.constraints.Size;

public record UpdateProductImageRequest(
        @Size(max = 60, message = "Tên màu tối đa 60 ký tự.")
        String colorName,

        @Size(max = 255, message = "Văn bản thay thế tối đa 255 ký tự.")
        String altText,

        Integer displayOrder,

        Boolean isPrimary
) {
}
