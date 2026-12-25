package com.snidel.store.order.dto.request;

import com.snidel.store.payment.api.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PlaceOrderRequest(
        Long addressId,

        @Size(max = 150, message = "Tên người nhận tối đa 150 ký tự.")
        String recipientName,

        @Size(max = 20, message = "Số điện thoại tối đa 20 ký tự.")
        String recipientPhone,

        @Size(max = 500, message = "Địa chỉ giao hàng tối đa 500 ký tự.")
        String shippingAddress,

        @NotNull(message = "Phương thức thanh toán không được để trống.")
        PaymentMethod paymentMethod,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.")
        String note,

        @Size(max = 50, message = "Mã giảm giá tối đa 50 ký tự.")
        String voucherCode,

        @Size(max = 20, message = "Phương thức vận chuyển tối đa 20 ký tự.")
        String shippingMethod,

        @Size(max = 100, message = "Tỉnh/thành giao hàng tối đa 100 ký tự.")
        String shippingProvince,

        @Size(max = 64, message = "Mã giữ chỗ tồn kho tối đa 64 ký tự.")
        String reservationToken,

        Boolean useStoreCredit
) {
    public PlaceOrderRequest(
            Long addressId,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            PaymentMethod paymentMethod,
            String note
    ) {
        this(addressId, recipientName, recipientPhone, shippingAddress, paymentMethod, note, null, null, null, null, null);
    }

    public PlaceOrderRequest(
            Long addressId,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            PaymentMethod paymentMethod,
            String note,
            String voucherCode
    ) {
        this(addressId, recipientName, recipientPhone, shippingAddress, paymentMethod, note, voucherCode, null, null, null, null);
    }

    public PlaceOrderRequest(
            Long addressId,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            PaymentMethod paymentMethod,
            String note,
            String voucherCode,
            String shippingMethod,
            String shippingProvince
    ) {
        this(addressId, recipientName, recipientPhone, shippingAddress, paymentMethod, note,
                voucherCode, shippingMethod, shippingProvince, null, null);
    }

    public PlaceOrderRequest(
            Long addressId,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            PaymentMethod paymentMethod,
            String note,
            String voucherCode,
            String shippingMethod,
            String shippingProvince,
            String reservationToken
    ) {
        this(addressId, recipientName, recipientPhone, shippingAddress, paymentMethod, note,
                voucherCode, shippingMethod, shippingProvince, reservationToken, null);
    }
}
