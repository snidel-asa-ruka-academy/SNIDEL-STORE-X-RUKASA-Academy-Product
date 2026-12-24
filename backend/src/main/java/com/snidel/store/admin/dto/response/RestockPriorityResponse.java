package com.snidel.store.admin.dto.response;

public record RestockPriorityResponse(
        Long productId,
        String productName,
        String productSlug,
        long waitingRestockCount,
        long wishlistCount,
        long totalStock,
        long demandScore
) {
}
