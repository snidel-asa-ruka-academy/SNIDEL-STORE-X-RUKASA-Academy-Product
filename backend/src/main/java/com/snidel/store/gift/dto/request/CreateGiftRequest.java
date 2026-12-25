package com.snidel.store.gift.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateGiftRequest(
        @NotBlank(message = "Tên người gửi không được để trống.")
        @Size(max = 120, message = "Tên người gửi tối đa 120 ký tự.")
        String senderName,

        @NotBlank(message = "Tên người nhận không được để trống.")
        @Size(max = 120, message = "Tên người nhận tối đa 120 ký tự.")
        String recipientName,

        @Size(max = 500, message = "Lời nhắn tối đa 500 ký tự.")
        String giftMessage,

        @NotBlank(message = "Sản phẩm không được để trống.")
        @Size(max = 220, message = "Slug sản phẩm tối đa 220 ký tự.")
        String productSlug,

        @Size(max = 16, message = "Mã bộ sưu tập tối đa 16 ký tự.")
        String editionCode
) {
}
