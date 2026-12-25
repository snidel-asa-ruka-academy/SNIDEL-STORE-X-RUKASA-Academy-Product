package com.snidel.store.lookbook.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record LookbookResponse(
        Long id,
        String shareSlug,
        String title,
        String description,
        String editionCode,
        String creatorName,
        int viewCount,
        boolean isPublic,
        List<LookbookItemResponse> items,
        BigDecimal totalPrice,
        Instant createdAt,
        long referralCount
) {

    public LookbookResponse(
            Long id,
            String shareSlug,
            String title,
            String description,
            String editionCode,
            String creatorName,
            int viewCount,
            boolean isPublic,
            List<LookbookItemResponse> items,
            BigDecimal totalPrice,
            Instant createdAt
    ) {
        this(id, shareSlug, title, description, editionCode, creatorName, viewCount, isPublic,
                items, totalPrice, createdAt, 0L);
    }
}
