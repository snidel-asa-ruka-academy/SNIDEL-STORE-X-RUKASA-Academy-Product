package com.snidel.store.order.dto.response;

import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record OrderSummaryResponse(
        String orderCode,
        OrderStatus status,
        PaymentMethod paymentMethod,
        PaymentStatus paymentStatus,
        BigDecimal totalAmount,
        int itemCount,
        Instant createdAt,
        String orderType,
        BigDecimal depositAmount,
        BigDecimal remainingAmount,
        Instant balanceDueAt,
        BigDecimal storeCreditUsed,
        int pointsEarned
) {
    public OrderSummaryResponse(
            String orderCode,
            OrderStatus status,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            BigDecimal totalAmount,
            int itemCount,
            Instant createdAt,
            String orderType,
            BigDecimal depositAmount,
            BigDecimal remainingAmount,
            Instant balanceDueAt
    ) {
        this(orderCode, status, paymentMethod, paymentStatus, totalAmount, itemCount, createdAt,
                orderType, depositAmount, remainingAmount, balanceDueAt, BigDecimal.ZERO, 0);
    }

    public OrderSummaryResponse(
            String orderCode,
            OrderStatus status,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            BigDecimal totalAmount,
            int itemCount,
            Instant createdAt
    ) {
        this(orderCode, status, paymentMethod, paymentStatus, totalAmount, itemCount, createdAt,
                "STANDARD", BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO, 0);
    }
}
