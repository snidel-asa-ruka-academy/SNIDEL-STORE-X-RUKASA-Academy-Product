package com.snidel.store.restock.dto.response;

import com.snidel.store.restock.entity.RestockStatus;

import java.time.Instant;

public record RestockSubscriptionResponse(
        Long id,
        Long productId,
        Long variantId,
        String email,
        RestockStatus status,
        Instant createdAt,
        Instant notifiedAt
) {
}
