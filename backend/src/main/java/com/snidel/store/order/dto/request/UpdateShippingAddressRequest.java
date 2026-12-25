package com.snidel.store.order.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateShippingAddressRequest(
        @NotBlank(message = "Tên người nhận không được để trống.")
        @Size(max = 150, message = "Tên người nhận tối đa 150 ký tự.")
        String recipientName,

        @NotBlank(message = "Số điện thoại không được để trống.")
        @Size(max = 20, message = "Số điện thoại tối đa 20 ký tự.")
        String recipientPhone,

        @NotBlank(message = "Địa chỉ giao hàng không được để trống.")
        @Size(max = 500, message = "Địa chỉ giao hàng tối đa 500 ký tự.")
        String shippingAddress,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.")
        String note
) {
}
