package com.snidel.store.voucher.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record VoucherPreviewRequest(
        @NotBlank(message = "Mã giảm giá không được để trống.")
        @Size(max = 50, message = "Mã giảm giá tối đa 50 ký tự.")
        String code,

        @NotNull(message = "Giá trị đơn hàng không được để trống.")
        @DecimalMin(value = "0", message = "Giá trị đơn hàng phải lớn hơn hoặc bằng 0.")
        BigDecimal subtotal,

        @DecimalMin(value = "0", message = "Phí vận chuyển phải lớn hơn hoặc bằng 0.")
        BigDecimal shippingFee
) {
}
