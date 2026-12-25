package com.snidel.store.catalog.dto.response;

public record DemandSignalsResponse(
        String productSlug,
        long waitingRestockCount,
        long wishlistCount
) {
}
