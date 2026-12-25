package com.snidel.store.lookbook.listener;

import com.snidel.store.lookbook.service.LookbookReferralService;
import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.shared.event.OrderStatusChangedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Component
@RequiredArgsConstructor
public class LookbookReferralEventListener {

    private static final Set<String> VOID_STATUSES = Set.of("CANCELLED", "REJECTED", "DELIVERY_FAILED");

    private final LookbookReferralService referralService;
    private final OrderRepository orderRepository;

    @EventListener
    @Transactional
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        if (event.orderCode() == null) {
            return;
        }
        if ("COMPLETED".equals(event.toStatus())) {
            Order order = orderRepository.findByOrderCode(event.orderCode()).orElse(null);
            if (order != null) {
                referralService.settleForCompletedOrder(order);
            }
        } else if (VOID_STATUSES.contains(event.toStatus())) {
            referralService.voidForFailedOrder(event.orderCode());
        }
    }
}
