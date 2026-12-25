package com.snidel.store.order.service;

import com.snidel.store.catalog.api.CatalogApi;
import com.snidel.store.catalog.domain.StockMovementReason;
import com.snidel.store.order.domain.ActorType;
import com.snidel.store.order.domain.OrderStatus;
import com.snidel.store.order.dto.response.OrderDetailResponse;
import com.snidel.store.order.dto.response.OrderItemResponse;
import com.snidel.store.order.dto.response.OrderStatusHistoryResponse;
import com.snidel.store.order.dto.response.OrderSummaryResponse;
import com.snidel.store.order.dto.response.ShipmentResponse;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.entity.OrderItem;
import com.snidel.store.order.entity.OrderStatusHistory;
import com.snidel.store.order.entity.Shipment;
import com.snidel.store.order.repository.OrderItemRepository;
import com.snidel.store.order.repository.OrderStatusHistoryRepository;
import com.snidel.store.order.repository.ShipmentRepository;
import com.snidel.store.shared.dto.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
class OrderSupport {

    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final ShipmentRepository shipmentRepository;
    private final CatalogApi catalogApi;

    PageResponse<OrderSummaryResponse> toOrderSummaryPage(Page<Order> page) {
        List<Long> orderIds = page.getContent().stream().map(Order::getId).toList();
        Map<Long, Integer> itemCounts = new HashMap<>();
        if (!orderIds.isEmpty()) {
            for (OrderItem item : orderItemRepository.findByOrderIdIn(orderIds)) {
                itemCounts.merge(item.getOrderId(), item.getQuantity(), Integer::sum);
            }
        }
        Page<OrderSummaryResponse> mapped = page.map(o -> new OrderSummaryResponse(
                o.getOrderCode(),
                o.getStatus(),
                o.getPaymentMethod(),
                o.getPaymentStatus(),
                o.getTotalAmount(),
                itemCounts.getOrDefault(o.getId(), 0),
                o.getCreatedAt(),
                o.getOrderType(),
                o.getDepositAmount(),
                o.getRemainingAmount(),
                o.getBalanceDueAt(),
                o.getStoreCreditUsed(),
                o.getPointsEarned()
        ));
        return PageResponse.from(mapped);
    }

    OrderDetailResponse buildOrderDetail(Order order) {
        List<OrderItemResponse> items = orderItemRepository.findByOrderIdOrderByIdAsc(order.getId()).stream()
                .map(i -> new OrderItemResponse(
                        i.getId(),
                        i.getProductId(),
                        i.getVariantId(),
                        i.getProductNameSnapshot(),
                        i.getSkuSnapshot(),
                        i.getColorSnapshot(),
                        i.getSizeSnapshot(),
                        i.getImageUrlSnapshot(),
                        i.getUnitPrice(),
                        i.getQuantity(),
                        i.getLineTotal(),
                        i.getFulfillmentGroup()
                ))
                .toList();

        List<ShipmentResponse> shipments = shipmentRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()).stream()
                .map(OrderSupport::toShipmentResponse)
                .toList();

        List<OrderStatusHistoryResponse> history = historyRepository.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()).stream()
                .map(h -> new OrderStatusHistoryResponse(
                        h.getFromStatus(),
                        h.getToStatus(),
                        h.getActorType(),
                        h.getReason(),
                        h.getCreatedAt()
                ))
                .toList();

        return new OrderDetailResponse(
                order.getOrderCode(),
                order.getStatus(),
                order.getPaymentMethod(),
                order.getPaymentStatus(),
                order.getPaymentExpiresAt(),
                order.getSubtotal(),
                order.getShippingFee(),
                order.getDiscountAmount(),
                order.getTotalAmount(),
                order.getRecipientName(),
                order.getRecipientPhone(),
                order.getShippingAddressSnapshot(),
                order.getNote(),
                order.getCancelReason(),
                order.getCancelledBy(),
                items,
                shipments,
                history,
                order.getCreatedAt(),
                order.getOrderType(),
                order.getDepositAmount(),
                order.getRemainingAmount(),
                order.getBalanceDueAt(),
                order.getStoreCreditUsed(),
                order.getPointsEarned()
        );
    }

    void recordHistory(
            Long orderId,
            OrderStatus from,
            OrderStatus to,
            ActorType actorType,
            Long actorUserId,
            String reason
    ) {
        historyRepository.save(OrderStatusHistory.builder()
                .orderId(orderId)
                .fromStatus(from)
                .toStatus(to)
                .actorType(actorType)
                .actorUserId(actorUserId)
                .reason(reason)
                .build());
    }

    void restockOrderItems(Long orderId) {
        restockOrderItems(orderId, StockMovementReason.ORDER_CANCELLED, null, "SYSTEM", null, null);
    }

    void restockOrderItems(
            Long orderId,
            StockMovementReason reason,
            String referenceCode,
            String actorType,
            Long actorUserId,
            String note
    ) {
        List<OrderItem> items = new ArrayList<>(orderItemRepository.findByOrderIdOrderByIdAsc(orderId));
        items.sort(Comparator.comparing(OrderItem::getVariantId));
        for (OrderItem item : items) {
            catalogApi.increaseStock(
                    item.getVariantId(), item.getQuantity(), reason, referenceCode, actorType, actorUserId, note);
        }
    }

    static ShipmentResponse toShipmentResponse(Shipment s) {
        return new ShipmentResponse(
                s.getId(),
                s.getCarrier(),
                s.getTrackingCode(),
                s.getStatus(),
                s.getShippingFeeActual(),
                s.getCodAmount(),
                s.getCodCollectedAt(),
                s.getCodRemittedAt(),
                s.getShippedAt(),
                s.getDeliveredAt(),
                s.getCreatedAt()
        );
    }
}
