package com.snidel.store.wishlist.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record WishlistItemResponse(
        Long id,
        Long productId,
        String slug,
        String name,
        BigDecimal basePrice,
        String primaryImageUrl,
        String editionCode,
        Instant createdAt
) {
}
