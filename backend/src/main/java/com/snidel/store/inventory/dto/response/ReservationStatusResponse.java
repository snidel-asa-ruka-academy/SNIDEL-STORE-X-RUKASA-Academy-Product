package com.snidel.store.inventory.dto.response;

import java.time.Instant;

public record ReservationStatusResponse(
        String reservationToken,
        String status,
        Instant expiresAt,
        long remainingSeconds
) {
}
