package com.snidel.store.voucher.dto.response;

import com.snidel.store.voucher.domain.DiscountType;

import java.math.BigDecimal;

public record VoucherPreviewResponse(
        boolean valid,
        String code,
        String title,
        DiscountType discountType,
        BigDecimal discountAmount,
        BigDecimal shippingDiscount,
        String reason,
        BigDecimal minOrderAmount,
        BigDecimal shortfall
) {
}
