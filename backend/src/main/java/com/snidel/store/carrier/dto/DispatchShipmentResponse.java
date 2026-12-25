package com.snidel.store.carrier.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record DispatchShipmentResponse(
        Long shipmentId,
        String orderCode,
        String carrier,
        String trackingCode,
        boolean sandbox,
        String message,
        BigDecimal codAmount,
        Instant dispatchedAt
) {
}
