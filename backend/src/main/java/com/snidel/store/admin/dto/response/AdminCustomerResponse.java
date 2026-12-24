package com.snidel.store.admin.dto.response;

import com.snidel.store.identity.domain.UserStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record AdminCustomerResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        UserStatus status,
        long totalOrders,
        BigDecimal totalSpent,
        Instant lastOrderAt,
        Instant createdAt
) {
}
