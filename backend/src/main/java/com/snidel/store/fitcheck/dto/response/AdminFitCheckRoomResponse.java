package com.snidel.store.fitcheck.dto.response;

import java.time.Instant;

public record AdminFitCheckRoomResponse(
        String roomCode,
        String title,
        String creatorName,
        int itemCount,
        long voteCount,
        Instant createdAt
) {
}
