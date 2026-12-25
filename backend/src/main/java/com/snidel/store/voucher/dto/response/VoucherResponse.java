package com.snidel.store.voucher.dto.response;

import com.snidel.store.voucher.domain.DiscountType;

import java.math.BigDecimal;
import java.time.Instant;

public record VoucherResponse(
        Long id,
        String code,
        String title,
        String description,
        DiscountType discountType,
        BigDecimal discountValue,
        BigDecimal maxDiscount,
        BigDecimal minOrderAmount,
        Integer usageLimit,
        Integer perUserLimit,
        boolean firstOrderOnly,
        Integer usedCount,
        Integer remainingUses,
        Instant startsAt,
        Instant expiresAt,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
