package com.snidel.store.closet.dto.response;

import java.util.List;

public record ClosetOverviewResponse(
        List<PurchasedClosetItemResponse> purchasedItems,
        List<ClosetItemResponse> customItems
) {
}
