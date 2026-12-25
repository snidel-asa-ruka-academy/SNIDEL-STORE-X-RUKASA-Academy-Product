package com.snidel.store.gift.dto.response;

public record GiftVariantResponse(
        Long id,
        String colorName,
        String colorHex,
        String size,
        int stock
) {
}
