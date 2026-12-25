package com.snidel.store.order.dto.response;

import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.payment.api.PaymentMethod;
import com.snidel.store.payment.api.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderDetailResponse(
        String orderCode,
        OrderStatus status,
        PaymentMethod paymentMethod,
        PaymentStatus paymentStatus,
        Instant paymentExpiresAt,
        BigDecimal subtotal,
        BigDecimal shippingFee,
        BigDecimal discountAmount,
        BigDecimal totalAmount,
        String recipientName,
        String recipientPhone,
        String shippingAddress,
        String note,
        String cancelReason,
        ActorType cancelledBy,
        List<OrderItemResponse> items,
        List<ShipmentResponse> shipments,
        List<OrderStatusHistoryResponse> statusHistory,
        Instant createdAt,
        String orderType,
        BigDecimal depositAmount,
        BigDecimal remainingAmount,
        Instant balanceDueAt,
        BigDecimal storeCreditUsed,
        int pointsEarned
) {
    public OrderDetailResponse(
            String orderCode,
            OrderStatus status,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            Instant paymentExpiresAt,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal discountAmount,
            BigDecimal totalAmount,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            String note,
            String cancelReason,
            ActorType cancelledBy,
            List<OrderItemResponse> items,
            List<ShipmentResponse> shipments,
            List<OrderStatusHistoryResponse> statusHistory,
            Instant createdAt,
            String orderType,
            BigDecimal depositAmount,
            BigDecimal remainingAmount,
            Instant balanceDueAt
    ) {
        this(orderCode, status, paymentMethod, paymentStatus, paymentExpiresAt, subtotal, shippingFee,
                discountAmount, totalAmount, recipientName, recipientPhone, shippingAddress, note,
                cancelReason, cancelledBy, items, shipments, statusHistory, createdAt,
                orderType, depositAmount, remainingAmount, balanceDueAt, BigDecimal.ZERO, 0);
    }

    public OrderDetailResponse(
            String orderCode,
            OrderStatus status,
            PaymentMethod paymentMethod,
            PaymentStatus paymentStatus,
            Instant paymentExpiresAt,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal discountAmount,
            BigDecimal totalAmount,
            String recipientName,
            String recipientPhone,
            String shippingAddress,
            String note,
            String cancelReason,
            ActorType cancelledBy,
            List<OrderItemResponse> items,
            List<ShipmentResponse> shipments,
            List<OrderStatusHistoryResponse> statusHistory,
            Instant createdAt
    ) {
        this(orderCode, status, paymentMethod, paymentStatus, paymentExpiresAt, subtotal, shippingFee,
                discountAmount, totalAmount, recipientName, recipientPhone, shippingAddress, note,
                cancelReason, cancelledBy, items, shipments, statusHistory, createdAt,
                "STANDARD", BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO, 0);
    }
}
