package com.snidel.store.order.dto.response;

import java.math.BigDecimal;

public record ShippingQuoteResponse(
        String shippingMethod,
        String zone,
        BigDecimal shippingFee,
        BigDecimal freeShippingThreshold,
        boolean qualifiesForFreeShipping,
        String estimatedDays
) {
}
