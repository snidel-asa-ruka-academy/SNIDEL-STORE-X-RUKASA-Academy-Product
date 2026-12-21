package com.snidel.store.identity.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StaffChangePasswordRequest(
        @NotBlank(message = "Mật khẩu hiện tại không được để trống.")
        String currentPassword,

        @NotBlank(message = "Mật khẩu mới không được để trống.")
        @Size(min = 8, max = 128, message = "Mật khẩu mới phải có độ dài từ 8 đến 128 ký tự.")
        String newPassword
) {
}
