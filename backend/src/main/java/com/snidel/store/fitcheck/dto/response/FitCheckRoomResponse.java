package com.snidel.store.fitcheck.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record FitCheckRoomResponse(
        String roomCode,
        String title,
        String creatorName,
        List<FitCheckProductResponse> products,
        List<FitCheckVoteResponse> votes,
        Instant createdAt
) {

    public record FitCheckProductResponse(
            String slug,
            String name,
            BigDecimal basePrice,
            String primaryImageUrl,
            String editionCode,
            long voteCount
    ) {
    }

    public record FitCheckVoteResponse(
            String productSlug,
            String voterName,
            String reaction,
            String comment,
            Instant createdAt
    ) {
    }
}
