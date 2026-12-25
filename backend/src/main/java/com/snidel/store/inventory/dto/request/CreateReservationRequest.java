package com.snidel.store.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateReservationRequest(
        @NotBlank(message = "Mã phiên thanh toán không được để trống.")
        @Size(max = 128, message = "Mã phiên thanh toán tối đa 128 ký tự.")
        String checkoutSessionKey,

        @NotEmpty(message = "Danh sách sản phẩm giữ chỗ không được để trống.")
        List<@Valid ReservationItemInput> items
) {
    public record ReservationItemInput(
            @NotNull(message = "Biến thể sản phẩm không được để trống.")
            Long variantId,

            @Min(value = 1, message = "Số lượng giữ chỗ phải lớn hơn 0.")
            int quantity
    ) {
    }
}
