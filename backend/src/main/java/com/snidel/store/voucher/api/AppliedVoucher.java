package com.snidel.store.voucher.api;

import com.snidel.store.voucher.domain.DiscountType;

import java.math.BigDecimal;

/**
 * Discount computed and consumed server-side for an order.
 *
 * @param discountAmount  discount applied to the order subtotal (PERCENT / FIXED)
 * @param shippingDiscount discount applied to the shipping fee (FREESHIP)
 */
public record AppliedVoucher(
        String code,
        DiscountType discountType,
        BigDecimal discountAmount,
        BigDecimal shippingDiscount
) {
}
