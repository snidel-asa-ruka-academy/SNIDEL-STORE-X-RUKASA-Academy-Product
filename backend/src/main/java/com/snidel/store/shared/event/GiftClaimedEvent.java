package com.snidel.store.shared.event;

public record GiftClaimedEvent(
        Long giftOrderId,
        String giftToken,
        Long orderId,
        String orderCode,
        String recipientName
) {
}
