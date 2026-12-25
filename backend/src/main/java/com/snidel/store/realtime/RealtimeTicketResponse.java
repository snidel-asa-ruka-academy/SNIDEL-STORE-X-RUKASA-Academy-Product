package com.snidel.store.realtime;

import java.time.Instant;

public record RealtimeTicketResponse(
        String ticket,
        Instant expiresAt
) {
}
