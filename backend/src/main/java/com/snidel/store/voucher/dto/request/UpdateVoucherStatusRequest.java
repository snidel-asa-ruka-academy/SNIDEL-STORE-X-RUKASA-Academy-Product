package com.snidel.store.voucher.dto.request;

import jakarta.validation.constraints.NotNull;

public record UpdateVoucherStatusRequest(
        @NotNull(message = "Trạng thái hoạt động không được để trống.")
        Boolean active
) {
}
