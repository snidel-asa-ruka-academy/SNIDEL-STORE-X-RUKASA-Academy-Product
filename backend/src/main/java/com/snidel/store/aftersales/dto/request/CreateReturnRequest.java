package com.snidel.store.aftersales.dto.request;

import com.snidel.store.aftersales.domain.ReturnRequestType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateReturnRequest(
        @NotBlank(message = "Mã đơn hàng không được để trống.")
        @Size(max = 32, message = "Mã đơn hàng tối đa 32 ký tự.")
        String orderCode,

        Long orderItemId,

        @Size(max = 200, message = "Tên sản phẩm tối đa 200 ký tự.")
        String productName,

        @Size(max = 20, message = "Size hiện tại tối đa 20 ký tự.")
        String currentSize,

        @NotNull(message = "Loại yêu cầu không được để trống.")
        ReturnRequestType requestedType,

        @Size(max = 20, message = "Size muốn đổi tối đa 20 ký tự.")
        String requestedSize,

        @NotBlank(message = "Lý do không được để trống.")
        @Size(max = 1000, message = "Lý do tối đa 1000 ký tự.")
        String reason,

        @Email(message = "Email không hợp lệ.")
        @Size(max = 255, message = "Email tối đa 255 ký tự.")
        String contactEmail,

        @Size(max = 20, message = "Số điện thoại tối đa 20 ký tự.")
        String contactPhone,

        @Size(max = 500, message = "Link ảnh bằng chứng tối đa 500 ký tự.")
        String evidenceImageUrl
) {
}
