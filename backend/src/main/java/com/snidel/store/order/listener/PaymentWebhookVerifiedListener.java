package com.snidel.store.order.listener;

import com.snidel.store.order.entity.Order;
import com.snidel.store.order.repository.OrderRepository;
import com.snidel.store.payment.api.PaymentStatus;
import com.snidel.store.shared.event.PaymentWebhookVerifiedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentWebhookVerifiedListener {

    private final OrderRepository orderRepository;

    @EventListener
    @Transactional
    public void onPaymentWebhookVerified(PaymentWebhookVerifiedEvent event) {
        Order order = orderRepository.findByIdForUpdate(event.orderId()).orElse(null);
        if (order == null) {
            log.warn("PaymentWebhookVerifiedEvent received for missing orderId={}", event.orderId());
            return;
        }
        order.setPaymentStatus(event.fullyPaid() ? PaymentStatus.PAID : PaymentStatus.PARTIALLY_PAID);
        orderRepository.save(order);
        if (event.lateWebhook()) {
            log.warn("Late SePay payment marked PAID for cancelled/rejected orderCode={} — queued for manual refund",
                    order.getOrderCode());
        }
    }
}
