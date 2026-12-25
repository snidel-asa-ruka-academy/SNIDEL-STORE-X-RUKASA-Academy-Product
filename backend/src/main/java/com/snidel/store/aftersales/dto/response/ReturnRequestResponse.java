package com.snidel.store.aftersales.dto.response;

import com.snidel.store.aftersales.domain.ReturnRequestStatus;
import com.snidel.store.aftersales.domain.ReturnRequestType;

import java.time.Instant;

public record ReturnRequestResponse(
        Long id,
        Long orderId,
        String orderCode,
        Long orderItemId,
        String productName,
        String currentSize,
        ReturnRequestType requestedType,
        String requestedSize,
        String reason,
        String contactEmail,
        String contactPhone,
        String evidenceImageUrl,
        Boolean requestedSizeInStock,
        Integer requestedSizeStockCount,
        ReturnRequestStatus status,
        String adminNote,
        Instant createdAt,
        Instant updatedAt
) {
}
