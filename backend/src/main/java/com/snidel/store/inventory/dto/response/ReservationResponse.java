package com.snidel.store.inventory.dto.response;

import java.time.Instant;
import java.util.List;

public record ReservationResponse(
        String reservationToken,
        Instant expiresAt,
        long ttlSeconds,
        List<ReservationItemResponse> items
) {
    public record ReservationItemResponse(
            Long variantId,
            int reservedQty,
            int availableAfter
    ) {
    }
}
