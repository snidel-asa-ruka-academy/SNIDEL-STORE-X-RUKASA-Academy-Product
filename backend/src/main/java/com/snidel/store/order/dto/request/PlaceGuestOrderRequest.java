package com.snidel.store.order.dto.request;

import com.snidel.store.payment.api.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record PlaceGuestOrderRequest(
        @NotBlank(message = "Email khách hàng không được để trống.")
        @Email(message = "Email không hợp lệ.")
        @Size(max = 255, message = "Email tối đa 255 ký tự.")
        String guestEmail,

        @NotBlank(message = "Số điện thoại khách hàng không được để trống.")
        @Size(min = 8, max = 20, message = "Số điện thoại phải từ 8 đến 20 ký tự.")
        String guestPhone,

        @NotBlank(message = "Tên người nhận không được để trống.")
        @Size(max = 150, message = "Tên người nhận tối đa 150 ký tự.")
        String recipientName,

        @NotBlank(message = "Số điện thoại người nhận không được để trống.")
        @Size(min = 8, max = 20, message = "Số điện thoại người nhận phải từ 8 đến 20 ký tự.")
        String recipientPhone,

        @NotBlank(message = "Địa chỉ giao hàng không được để trống.")
        @Size(max = 500, message = "Địa chỉ giao hàng tối đa 500 ký tự.")
        String shippingAddress,

        @NotNull(message = "Phương thức thanh toán không được để trống.")
        PaymentMethod paymentMethod,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.")
        String note,

        @NotEmpty(message = "Danh sách sản phẩm không được để trống.")
        List<@Valid GuestOrderItemInput> items,

        @Size(max = 50, message = "Mã giảm giá tối đa 50 ký tự.")
        String voucherCode,

        @Size(max = 20, message = "Phương thức vận chuyển tối đa 20 ký tự.")
        String shippingMethod,

        @Size(max = 100, message = "Tỉnh/thành giao hàng tối đa 100 ký tự.")
        String shippingProvince,

        @Size(max = 64, message = "Mã giữ chỗ tồn kho tối đa 64 ký tự.")
        String reservationToken
) {
    public PlaceGuestOrderRequest(
            String guestEmail,
            String guestPhone,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            PaymentMethod paymentMethod,
            String note,
            List<GuestOrderItemInput> items
    ) {
        this(guestEmail, guestPhone, recipientName, recipientPhone, shippingAddress,
                paymentMethod, note, items, null, null, null, null);
    }

    public PlaceGuestOrderRequest(
            String guestEmail,
            String guestPhone,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            PaymentMethod paymentMethod,
            String note,
            List<GuestOrderItemInput> items,
            String voucherCode
    ) {
        this(guestEmail, guestPhone, recipientName, recipientPhone, shippingAddress,
                paymentMethod, note, items, voucherCode, null, null, null);
    }

    public PlaceGuestOrderRequest(
            String guestEmail,
            String guestPhone,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            PaymentMethod paymentMethod,
            String note,
            List<GuestOrderItemInput> items,
            String voucherCode,
            String shippingMethod,
            String shippingProvince
    ) {
        this(guestEmail, guestPhone, recipientName, recipientPhone, shippingAddress,
                paymentMethod, note, items, voucherCode, shippingMethod, shippingProvince, null);
    }
}
