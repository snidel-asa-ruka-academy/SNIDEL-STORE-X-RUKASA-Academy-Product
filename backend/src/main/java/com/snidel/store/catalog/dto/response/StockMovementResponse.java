package com.snidel.store.catalog.dto.response;

import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.catalog.entity.StockMovement;

import java.time.Instant;

public record StockMovementResponse(
        Long id,
        Long variantId,
        int delta,
        int beforeStock,
        int afterStock,
        StockMovementReason reasonType,
        String referenceCode,
        String actorType,
        Long actorUserId,
        String note,
        Instant createdAt
) {
    public static StockMovementResponse from(StockMovement movement) {
        return new StockMovementResponse(
                movement.getId(),
                movement.getVariantId(),
                movement.getDelta(),
                movement.getBeforeStock(),
                movement.getAfterStock(),
                movement.getReasonType(),
                movement.getReferenceCode(),
                movement.getActorType(),
                movement.getActorUserId(),
                movement.getNote(),
                movement.getCreatedAt()
        );
    }
}
