package com.snidel.store.gift.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ClaimGiftRequest(
        @NotNull(message = "Biến thể sản phẩm không được để trống.")
        Long variantId,

        @NotBlank(message = "Số điện thoại người nhận không được để trống.")
        @Size(max = 20, message = "Số điện thoại tối đa 20 ký tự.")
        String recipientPhone,

        @NotBlank(message = "Địa chỉ giao hàng không được để trống.")
        @Size(max = 500, message = "Địa chỉ giao hàng tối đa 500 ký tự.")
        String shippingAddress
) {
}
