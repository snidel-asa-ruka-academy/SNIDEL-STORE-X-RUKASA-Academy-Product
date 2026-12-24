package com.snidel.store.closet.dto.response;

import java.time.Instant;

public record ClosetItemResponse(
        Long id,
        String name,
        String category,
        String colorName,
        String notes,
        String imageUrl,
        Instant createdAt
) {
}
