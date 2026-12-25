package com.snidel.store.lookbook.dto.response;

import java.time.Instant;

public record AdminLookbookResponse(
        Long id,
        String shareSlug,
        String title,
        String editionCode,
        String creatorName,
        String creatorEmail,
        long itemCount,
        int viewCount,
        long referralCount,
        boolean isPublic,
        Instant createdAt
) {
}
