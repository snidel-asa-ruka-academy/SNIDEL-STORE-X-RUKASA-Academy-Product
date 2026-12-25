package com.snidel.store.loyalty.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record LoyaltyTxResponse(
        Long id,
        String txType,
        BigDecimal delta,
        BigDecimal balanceAfter,
        String referenceCode,
        String note,
        Instant createdAt
) {
}
