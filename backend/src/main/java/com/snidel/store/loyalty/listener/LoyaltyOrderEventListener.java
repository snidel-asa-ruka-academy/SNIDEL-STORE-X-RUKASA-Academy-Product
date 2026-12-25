package com.snidel.store.loyalty.listener;

import com.snidel.store.loyalty.api.LoyaltyApi;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class LoyaltyOrderEventListener {

    private static final Set<String> REFUND_STATUSES = Set.of("CANCELLED", "REJECTED", "DELIVERY_FAILED");

    private final LoyaltyApi loyaltyApi;
    private final OrderRepository orderRepository;

    @EventListener
    @Transactional
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        if (event.userId() == null || event.orderId() == null) {
            return;
        }
        Order order = orderRepository.findById(event.orderId()).orElse(null);
        if (order == null) {
            return;
        }
        if ("COMPLETED".equals(event.toStatus())) {
            int earned = loyaltyApi.awardPointsForCompletedOrder(
                    event.userId(),
                    order.getOrderCode(),
                    order.getTotalAmount(),
                    order.getShippingFee()
            );
            if (earned > 0) {
                order.setPointsEarned(earned);
                orderRepository.save(order);
            }
        } else if (REFUND_STATUSES.contains(event.toStatus())) {
            BigDecimal creditUsed = order.getStoreCreditUsed();
            if (creditUsed != null && creditUsed.compareTo(BigDecimal.ZERO) > 0) {
                loyaltyApi.refundStoreCreditForOrder(
                        event.userId(),
                        creditUsed,
                        order.getOrderCode(),
                        "Hoàn Store Credit do đơn hàng " + order.getOrderCode() + " chuyển sang " + event.toStatus() + "."
                );
            }
        }
    }
}
