package com.snidel.store.voucher.api;

import com.snidel.store.voucher.domain.DiscountType;

import java.math.BigDecimal;

public record VoucherSummary(
        String code,
        String title,
        DiscountType discountType,
        BigDecimal discountValue,
        BigDecimal maxDiscount,
        BigDecimal minOrderAmount
) {
}
