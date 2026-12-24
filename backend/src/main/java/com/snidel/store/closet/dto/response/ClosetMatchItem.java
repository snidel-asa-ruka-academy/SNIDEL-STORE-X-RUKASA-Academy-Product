package com.snidel.store.closet.dto.response;

public record ClosetMatchItem(
        String source,
        String itemName,
        String category,
        String reason,
        String color
) {
}
