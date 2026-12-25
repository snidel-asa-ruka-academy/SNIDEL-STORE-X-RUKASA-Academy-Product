package com.snidel.store.identity.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StaffLoginRequest(
        @NotBlank(message = "Email không được để trống.")
        @Email(message = "Email không đúng định dạng.")
        @Size(max = 255, message = "Email tối đa 255 ký tự.")
        String email,

        @NotBlank(message = "Mật khẩu không được để trống.")
        @Size(max = 128, message = "Mật khẩu tối đa 128 ký tự.")
        String password,

        @Size(max = 10, message = "Mã MFA không hợp lệ.")
        String totpCode
) {
    public StaffLoginRequest(String email, String password) {
        this(email, password, null);
    }
}
