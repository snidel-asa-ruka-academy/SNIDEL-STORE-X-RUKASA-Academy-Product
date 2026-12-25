package com.snidel.store.loyalty.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record AdminAdjustStoreCreditRequest(
        @NotNull(message = "Số tiền điều chỉnh không được để trống.")
        BigDecimal amountDelta,

        @NotBlank(message = "Bắt buộc nhập lý do điều chỉnh ví Store Credit.")
        @Size(max = 300, message = "Lý do tối đa 300 ký tự.")
        String note
) {
}
