package com.snidel.store.lookbook.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RecordLookbookReferralRequest(
        @NotBlank(message = "Mã chia sẻ lookbook không được để trống.")
        @Size(max = 64, message = "Mã chia sẻ lookbook tối đa 64 ký tự.")
        String shareSlug,

        @NotBlank(message = "Mã đơn hàng không được để trống.")
        @Size(max = 32, message = "Mã đơn hàng tối đa 32 ký tự.")
        String orderCode
) {
}
